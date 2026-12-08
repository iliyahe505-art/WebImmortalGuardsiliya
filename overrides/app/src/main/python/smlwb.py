import base64
import random
import socket
import threading
import time

import dns.message
import dns.rcode
import dns.rdatatype
import requests

listen_PORT = 4525
num_fragment = 12
fragment_sleep = 0.0001
is_logging = False
DNS_url = "https://sky.rethinkdns.com/?dns="
DNS_PROVIDERS = {
    "rethink": "https://sky.rethinkdns.com/?dns=",
    "cloudflare": "https://cloudflare-dns.com/dns-query?dns=",
    "quad9": "https://dns.quad9.net/dns-query?dns=",
}
offline_DNS = {
    "sky.rethinkdns.com": "172.67.162.27",
    "cloudflare-dns.com": "1.1.1.1",
    "dns.quad9.net": "9.9.9.9",
}
my_socket_timeout = 15
my_connect_timeout = 5
my_dns_timeout = (3, 5)
LINE_BREAK = bytes((13, 10))
LINE_BREAK_TEXT = chr(13) + chr(10)

DNS_cache = {}
DNS_cache_lock = threading.Lock()
_provider_health_lock = threading.Lock()
_provider_cooldowns = {}
PROVIDER_COOLDOWN_SECONDS = 30
_stats_lock = threading.Lock()
_stats = {
    "dns_queries": 0,
    "dns_cache_hits": 0,
    "dns_fallbacks": 0,
    "dns_failures": 0,
    "bytes_up": 0,
    "bytes_down": 0,
    "active_connections": 0,
}
_session_local = threading.local()
_stop_event = threading.Event()
_server_instance = None


def configure(dns_url):
    global DNS_url
    DNS_url = str(dns_url)
    with DNS_cache_lock:
        DNS_cache.clear()


def get_stats():
    with _stats_lock:
        return dict(_stats)


def _bump_stat(key, amount=1):
    with _stats_lock:
        _stats[key] = _stats.get(key, 0) + amount


def _mark_provider_failure(endpoint):
    with _provider_health_lock:
        _provider_cooldowns[endpoint] = time.monotonic() + PROVIDER_COOLDOWN_SECONDS


def _mark_provider_success(endpoint):
    with _provider_health_lock:
        _provider_cooldowns.pop(endpoint, None)


def _session():
    session = getattr(_session_local, "session", None)
    if session is None:
        session = requests.Session()
        session.trust_env = False
        _session_local.session = session
    return session


class DnsOverFragment:
    def __init__(self):
        self.url = DNS_url
        preferred = [url for url in DNS_PROVIDERS.values() if url == self.url]
        if not preferred:
            preferred = [self.url]
        self.urls = preferred + [url for url in DNS_PROVIDERS.values() if url not in preferred]
        self.fragment_proxy = {"https": "http://127.0.0.1:" + str(listen_PORT)}

    def query(self, server_name):
        name = server_name.rstrip(".").lower()
        bootstrap_ip = offline_DNS.get(name)
        if bootstrap_ip:
            return [bootstrap_ip]

        now = time.monotonic()
        with DNS_cache_lock:
            cached = DNS_cache.get(name)
            if cached and cached[1] > now:
                _bump_stat("dns_cache_hits")
                return list(cached[0])
            if cached:
                DNS_cache.pop(name, None)

        _bump_stat("dns_queries")
        query_message = dns.message.make_query(name, "A")
        query_base64 = base64.urlsafe_b64encode(query_message.to_wire()).decode("ascii").rstrip("=")

        with _provider_health_lock:
            endpoints = [
                endpoint for endpoint in self.urls
                if _provider_cooldowns.get(endpoint, 0) <= now
            ]
        if not endpoints:
            endpoints = list(self.urls)

        preferred_endpoint = self.urls[0] if self.urls else None
        for endpoint in endpoints:
            response = None
            try:
                response = _session().get(
                    endpoint + query_base64,
                    headers={"accept": "application/dns-message"},
                    proxies=self.fragment_proxy,
                    timeout=my_dns_timeout,
                )
                content_type = response.headers.get("content-type", "").split(";", 1)[0].strip().lower()
                if response.status_code != 200 or content_type != "application/dns-message":
                    _mark_provider_failure(endpoint)
                    continue
                answer = dns.message.from_wire(response.content)
                _mark_provider_success(endpoint)
                if answer.rcode() != dns.rcode.NOERROR:
                    continue

                addresses = []
                ttl_values = []
                for record in answer.answer:
                    if record.rdtype == dns.rdatatype.A:
                        ttl_values.append(int(record.ttl))
                        for item in record:
                            if item.address not in addresses:
                                addresses.append(item.address)
                if addresses:
                    ttl = max(0, min(min(ttl_values), 600)) if ttl_values else 0
                    if ttl:
                        with DNS_cache_lock:
                            DNS_cache[name] = (addresses, time.monotonic() + ttl)
                    if endpoint != preferred_endpoint:
                        _bump_stat("dns_fallbacks")
                    return addresses
            except Exception as exc:
                _mark_provider_failure(endpoint)
                if is_logging:
                    print("DoH provider failed:", endpoint, repr(exc))
            finally:
                if response is not None:
                    response.close()

        _bump_stat("dns_failures")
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
        while not _stop_event.is_set():
            data = backend_sock.recv(16384)
            if not data:
                break
            client_sock.sendall(data)
            _bump_stat("bytes_down", len(data))
    except Exception as exc:
        if is_logging and not _stop_event.is_set():
            print("Downstream closed:", repr(exc))
    finally:
        _close_socket(backend_sock)
        _close_socket(client_sock)


def extract_server_name_and_port(data):
    request_line = data.split(LINE_BREAK, 1)[0].decode("ascii", errors="replace")
    parts = request_line.split()
    if len(parts) < 2:
        raise ValueError("Invalid proxy request")
    host_port = parts[1]
    if ":" not in host_port:
        raise ValueError("CONNECT request has no port")
    host, port = host_port.rsplit(":", 1)
    port_number = int(port)
    if not 1 <= port_number <= 65535:
        raise ValueError("Invalid destination port")
    return host.strip("[]").rstrip(".").lower(), port_number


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
        self.connection_slots = threading.BoundedSemaphore(64)

    def _serve_client(self, client_sock):
        _bump_stat("active_connections")
        try:
            self.my_upstream(client_sock)
        finally:
            _bump_stat("active_connections", -1)
            with self.clients_lock:
                self.clients.discard(client_sock)
            self.connection_slots.release()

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

            if not self.connection_slots.acquire(blocking=False):
                try:
                    client_sock.sendall(LINE_BREAK.join([
                        b"HTTP/1.1 503 Service Unavailable",
                        b"Connection: close",
                        b"",
                        b"",
                    ]))
                except Exception:
                    pass
                _close_socket(client_sock)
                continue

            client_sock.settimeout(my_socket_timeout)
            client_sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            with self.clients_lock:
                self.clients.add(client_sock)
            try:
                threading.Thread(target=self._serve_client, args=(client_sock,), daemon=True).start()
            except Exception:
                with self.clients_lock:
                    self.clients.discard(client_sock)
                self.connection_slots.release()
                _close_socket(client_sock)

    def handle_client_request(self, client_socket):
        data = client_socket.recv(16384)
        if not data:
            return None
        if data.startswith(b"CONNECT "):
            server_name, server_port = extract_server_name_and_port(data)
        elif data.startswith((b"GET ", b"POST ")):
            first_line = data.split(LINE_BREAK, 1)[0].decode("latin-1", errors="replace")
            parts = first_line.split()
            if len(parts) < 2:
                raise ValueError("Invalid HTTP request")
            target = parts[1].replace("http://", "https://", 1)
            response = LINE_BREAK_TEXT.join([
                "HTTP/1.1 302 Found",
                "Location: " + target,
                "Proxy-agent: Alaki/1.4.0",
                "Connection: close",
                "",
                "",
            ])
            client_socket.sendall(response.encode("latin-1"))
            _close_socket(client_socket)
            return None
        else:
            response = LINE_BREAK.join([
                b"HTTP/1.1 400 Bad Request",
                b"Connection: close",
                b"",
                b"",
            ])
            client_socket.sendall(response)
            _close_socket(client_socket)
            return None

        server_socket = None
        try:
            server_socket = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            server_socket.settimeout(my_connect_timeout)
            server_socket.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            try:
                socket.inet_aton(server_name)
                server_ips = [server_name]
            except OSError:
                server_ips = self.DoH.query(server_name)
            if not server_ips:
                raise OSError("DNS lookup failed for " + server_name)
            last_error = None
            connected = False
            for server_ip in server_ips:
                try:
                    server_socket.connect((server_ip, server_port))
                    connected = True
                    break
                except OSError as exc:
                    last_error = exc
                    _close_socket(server_socket)
                    server_socket = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
                    server_socket.settimeout(my_connect_timeout)
                    server_socket.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            if not connected:
                raise last_error or OSError("Unable to connect to any resolved address")
            # Keep established streams alive across long idle periods.
            server_socket.settimeout(None)
            client_socket.settimeout(None)
            response = LINE_BREAK.join([
                b"HTTP/1.1 200 Connection established",
                b"Proxy-agent: Alaki/1.4.0",
                b"",
                b"",
            ])
            client_socket.sendall(response)
            return server_socket
        except Exception as exc:
            if is_logging:
                print("Upstream connection failed:", repr(exc))
            try:
                client_socket.sendall(LINE_BREAK.join([
                    b"HTTP/1.1 502 Bad Gateway",
                    b"Connection: close",
                    b"",
                    b"",
                ]))
            except Exception:
                pass
            _close_socket(client_socket)
            if server_socket is not None:
                _close_socket(server_socket)
            return None

    def my_upstream(self, client_sock):
        backend_sock = None
        try:
            backend_sock = self.handle_client_request(client_sock)
            if backend_sock is None:
                return
            first_data = True
            while not _stop_event.is_set():
                data = client_sock.recv(16384)
                if not data:
                    break
                if first_data:
                    first_data = False
                    threading.Thread(
                        target=my_downstream, args=(backend_sock, client_sock), daemon=True
                    ).start()
                    send_data_in_fragment(data, backend_sock)
                else:
                    backend_sock.sendall(data)
                _bump_stat("bytes_up", len(data))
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
    print("Alaki proxy listening at 127.0.0.1:" + str(listen_PORT))
    server = ThreadedServer("127.0.0.1", listen_PORT)
    _server_instance = server
    try:
        server.listen()
    finally:
        server.close()
        if _server_instance is server:
            _server_instance = None
