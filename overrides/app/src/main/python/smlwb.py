import base64
import random
import socket
import threading
import time

import dns.message
import dns.rdatatype
import requests

listen_PORT = 4525
num_fragment = 300
fragment_sleep = 0.001
is_logging = False
DNS_url = "https://sky.rethinkdns.com/?dns="
offline_DNS = {"sky.rethinkdns.com": "172.67.162.27"}
my_socket_timeout = 21
first_time_sleep = 0.1
accept_time_sleep = 0.01

DNS_cache = {}
IP_DL_traffic = {}
IP_UL_traffic = {}

_stop_event = threading.Event()
_server_instance = None


class DnsOverFragment:
    def __init__(self):
        self.url = DNS_url
        self.req = requests.Session()
        self.fragment_proxy = {"https": "http://127.0.0.1:" + str(listen_PORT)}

    def query(self, server_name):
        offline_ip = offline_DNS.get(server_name)
        if offline_ip:
            return offline_ip

        cached_ip = DNS_cache.get(server_name)
        if cached_ip:
            return cached_ip

        try:
            query_message = dns.message.make_query(server_name, "A")
            query_base64 = base64.urlsafe_b64encode(query_message.to_wire()).decode("ascii").rstrip("=")
            query_url = self.url + query_base64
            response = self.req.get(
                query_url,
                params={"type": "A", "ct": "application/dns-message"},
                headers={"accept": "application/dns-message"},
                proxies=self.fragment_proxy,
                timeout=my_socket_timeout,
            )
            content_type = response.headers.get("content-type", "").split(";", 1)[0].strip().lower()
            if response.status_code != 200 or content_type != "application/dns-message":
                if is_logging:
                    print("DoH request failed:", response.status_code, response.reason)
                return None

            answer = dns.message.from_wire(response.content)
            for record in answer.answer:
                if record.rdtype == dns.rdatatype.A and len(record):
                    resolved_ip = record[0].address
                    DNS_cache[server_name] = resolved_ip
                    return resolved_ip
        except Exception as exc:
            if is_logging:
                print("DoH error:", repr(exc))
        return None


def _close_socket(sock):
    try:
        sock.shutdown(socket.SHUT_RDWR)
    except Exception:
        pass
    try:
        sock.close()
    except Exception:
        pass


def my_downstream(backend_sock, client_sock):
    try:
        this_ip = backend_sock.getpeername()[0]
        IP_DL_traffic[this_ip] = IP_DL_traffic.get(this_ip, 0)
        while not _stop_event.is_set():
            data = backend_sock.recv(16384)
            if not data:
                break
            client_sock.sendall(data)
            IP_DL_traffic[this_ip] += len(data)
    except Exception as exc:
        if is_logging and not _stop_event.is_set():
            print("Downstream closed:", repr(exc))
    finally:
        _close_socket(backend_sock)
        _close_socket(client_sock)


def extract_server_name_and_port(data):
    request_line = data.split(b"\r\n", 1)[0].decode("ascii", errors="replace")
    parts = request_line.split()
    if len(parts) < 2:
        raise ValueError("Invalid proxy request")
    host_port = parts[1]
    if ":" not in host_port:
        raise ValueError("CONNECT request has no port")
    host, port = host_port.rsplit(":", 1)
    return host.strip("[]"), int(port)


class ThreadedServer:
    def __init__(self, host, port):
        self.DoH = DnsOverFragment()
        self.host = host
        self.port = port
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.sock.settimeout(1.0)
        self.sock.bind((self.host, self.port))
        self.clients = set()
        self.clients_lock = threading.Lock()

    def _serve_client(self, client_sock):
        try:
            self.my_upstream(client_sock)
        finally:
            with self.clients_lock:
                self.clients.discard(client_sock)

    def close(self):
        _close_socket(self.sock)
        with self.clients_lock:
            clients = list(self.clients)
        for client in clients:
            _close_socket(client)

    def listen(self):
        self.sock.listen(128)
        while not _stop_event.is_set():
            try:
                client_sock, _ = self.sock.accept()
            except socket.timeout:
                continue
            except OSError:
                if _stop_event.is_set():
                    break
                raise

            client_sock.settimeout(my_socket_timeout)
            with self.clients_lock:
                self.clients.add(client_sock)
            thread_up = threading.Thread(target=self._serve_client, args=(client_sock,), daemon=True)
            thread_up.start()

    def handle_client_request(self, client_socket):
        data = client_socket.recv(16384)
        if not data:
            return None

        if data.startswith(b"CONNECT "):
            server_name, server_port = extract_server_name_and_port(data)
        elif data.startswith((b"GET ", b"POST ")):
            first_line = data.split(b"\r\n", 1)[0].decode("latin-1", errors="replace")
            parts = first_line.split()
            if len(parts) < 2:
                raise ValueError("Invalid HTTP request")
            target = parts[1].replace("http://", "https://", 1)
            response = (
                "HTTP/1.1 302 Found\r\nLocation: " + target +
                "\r\nProxy-agent: WebImmortalGuards/1.2.0\r\nConnection: close\r\n\r\n"
            )
            client_socket.sendall(response.encode("latin-1"))
            _close_socket(client_socket)
            return None
        else:
            client_socket.sendall(b"HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n")
            _close_socket(client_socket)
            return None

        try:
            if is_logging:
                print(server_name, "-->", server_port)
            server_socket = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            server_socket.settimeout(my_socket_timeout)
            server_socket.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)

            try:
                socket.inet_aton(server_name)
                server_ip = server_name
            except OSError:
                server_ip = self.DoH.query(server_name)

            if not server_ip:
                raise OSError("DNS lookup failed for " + server_name)

            server_socket.connect((server_ip, server_port))
            client_socket.sendall(
                b"HTTP/1.1 200 Connection established\r\nProxy-agent: WebImmortalGuards/1.2.0\r\n\r\n"
            )
            return server_socket
        except Exception as exc:
            if is_logging:
                print("Upstream connection failed:", repr(exc))
            try:
                client_socket.sendall(b"HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n")
            except Exception:
                pass
            _close_socket(client_socket)
            try:
                server_socket.close()
            except Exception:
                pass
            return None

    def my_upstream(self, client_sock):
        backend_sock = None
        try:
            backend_sock = self.handle_client_request(client_sock)
            if backend_sock is None:
                return

            this_ip = backend_sock.getpeername()[0]
            IP_UL_traffic[this_ip] = IP_UL_traffic.get(this_ip, 0)
            first_data = True

            while not _stop_event.is_set():
                data = client_sock.recv(16384)
                if not data:
                    break

                if first_data:
                    first_data = False
                    time.sleep(first_time_sleep)
                    thread_down = threading.Thread(
                        target=my_downstream, args=(backend_sock, client_sock), daemon=True
                    )
                    thread_down.start()
                    send_data_in_fragment(data, backend_sock)
                else:
                    backend_sock.sendall(data)

                IP_UL_traffic[this_ip] += len(data)
        except Exception as exc:
            if is_logging and not _stop_event.is_set():
                print("Upstream closed:", repr(exc))
        finally:
            _close_socket(client_sock)
            if backend_sock is not None:
                _close_socket(backend_sock)


def send_data_in_fragment(data, sock):
    length = len(data)
    if length <= 2 or num_fragment <= 1:
        sock.sendall(data)
        return

    fragment_count = min(num_fragment, length)
    boundaries = sorted(random.sample(range(1, length), fragment_count - 1))
    previous = 0

    for boundary in boundaries:
        sock.sendall(data[previous:boundary])
        previous = boundary
        if fragment_sleep > 0:
            time.sleep(fragment_sleep)

    sock.sendall(data[previous:])


def prepare():
    _stop_event.clear()


def stop():
    _stop_event.set()
    server = _server_instance
    if server is not None:
        server.close()


def main():
    global _server_instance
    print("Now listening at: 127.0.0.1:" + str(listen_PORT))
    server = ThreadedServer("", listen_PORT)
    _server_instance = server
    try:
        server.listen()
    finally:
        server.close()
        _server_instance = None
