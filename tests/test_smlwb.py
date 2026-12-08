import sys
import time
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import dns.message
import dns.rrset

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "python"))
import smlwb


class DnsProxyTests(unittest.TestCase):
    def setUp(self):
        with smlwb.DNS_cache_lock:
            smlwb.DNS_cache.clear()
        with smlwb._stats_lock:
            for key in smlwb._stats:
                smlwb._stats[key] = 0
        with smlwb._provider_health_lock:
            smlwb._provider_cooldowns.clear()

    def test_bootstrap_addresses_are_returned_as_lists(self):
        resolver = smlwb.DnsOverFragment()
        self.assertEqual(resolver.query("cloudflare-dns.com"), ["1.1.1.1"])
        self.assertEqual(resolver.query("dns.quad9.net"), ["9.9.9.9"])

    def test_connect_request_parser(self):
        host, port = smlwb.extract_server_name_and_port(
            b"CONNECT youtube.com:443 HTTP/1.1\r\nHost: youtube.com\r\n\r\n"
        )
        self.assertEqual(host, "youtube.com")
        self.assertEqual(port, 443)

    def test_doh_fallback_returns_all_ipv4_addresses_and_caches_them(self):
        query = dns.message.make_query("cdn.example", "A")
        answer = dns.message.make_response(query)
        answer.answer.append(
            dns.rrset.from_text(
                "cdn.example.", 90, "IN", "A",
                "203.0.113.10", "203.0.113.11"
            )
        )

        failed = Mock(status_code=503, headers={}, content=b"")
        succeeded = Mock(
            status_code=200,
            headers={"content-type": "application/dns-message"},
            content=answer.to_wire(),
        )
        session = Mock()
        session.get.side_effect = [failed, succeeded]

        resolver = smlwb.DnsOverFragment()
        with patch.object(smlwb, "_session", return_value=session):
            addresses = resolver.query("cdn.example")
            cached_addresses = resolver.query("cdn.example")

        expected = ["203.0.113.10", "203.0.113.11"]
        self.assertCountEqual(addresses, expected)
        self.assertCountEqual(cached_addresses, expected)
        self.assertEqual(session.get.call_count, 2)
        self.assertEqual(smlwb.get_stats()["dns_fallbacks"], 1)
        self.assertEqual(smlwb.get_stats()["dns_cache_hits"], 1)

    def test_failed_provider_is_temporarily_skipped(self):
        def dns_response(name, ip):
            query = dns.message.make_query(name, "A")
            answer = dns.message.make_response(query)
            answer.answer.append(dns.rrset.from_text(name + ".", 60, "IN", "A", ip))
            return Mock(
                status_code=200,
                headers={"content-type": "application/dns-message"},
                content=answer.to_wire(),
            )

        failed = Mock(status_code=503, headers={}, content=b"")
        session = Mock()
        session.get.side_effect = [
            failed,
            dns_response("first.example", "203.0.113.20"),
            dns_response("second.example", "203.0.113.21"),
        ]
        resolver = smlwb.DnsOverFragment()
        with patch.object(smlwb, "_session", return_value=session):
            self.assertEqual(resolver.query("first.example"), ["203.0.113.20"])
            self.assertEqual(resolver.query("second.example"), ["203.0.113.21"])

        first_url = session.get.call_args_list[0].args[0]
        third_url = session.get.call_args_list[2].args[0]
        self.assertTrue(first_url.startswith(smlwb.DNS_PROVIDERS["rethink"]))
        self.assertTrue(third_url.startswith(smlwb.DNS_PROVIDERS["cloudflare"]))

    def test_expired_dns_cache_is_not_used(self):
        with smlwb.DNS_cache_lock:
            smlwb.DNS_cache["expired.example"] = (["203.0.113.1"], time.monotonic() - 1)
        resolver = smlwb.DnsOverFragment()
        fake_response = Mock(status_code=503, headers={}, content=b"")
        session = Mock()
        session.get.return_value = fake_response
        with patch.object(smlwb, "_session", return_value=session):
            result = resolver.query("expired.example")
        self.assertIsNone(result)
        self.assertEqual(session.get.call_count, 3)


if __name__ == "__main__":
    unittest.main()
