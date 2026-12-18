import unittest
from unittest.mock import patch
from pathlib import Path
import legacy_https_cutover as cut

class CutoverTests(unittest.TestCase):
    def setUp(self):
        self.template = (Path(__file__).parent / "nginx-brain.conf").read_text()

    def test_exact_template(self):
        changed = cut.plan_config(self.template, self.template)
        self.assertIn(cut.NEW_UPSTREAM, changed)
        self.assertIn("proxy_next_upstream off;", changed)
        self.assertIn("proxy_cache off;", changed)
        self.assertEqual(changed.replace(cut.NEW_UPSTREAM + "\n        proxy_next_upstream off;\n        proxy_cache off;", cut.OLD_UPSTREAM), self.template)

    def test_old_allowlist(self):
        old = self.template.replace(cut.ROUTES + "|assistant/ask", cut.ROUTES)
        self.assertEqual(cut.plan_config(old, self.template), cut.plan_config(self.template,self.template))

    def test_observed_static_fallback_preserved(self):
        # Exact VPS structure, including the original Guardian-only route.
        old = self.template.replace(cut.DENY_FALLBACK, """location / {
        root /var/www/brain.jamestraynor.co.uk;
        index index.html;
        try_files $uri $uri/ =404;
    }""").replace(cut.ROUTES + "|assistant/ask", cut.ROUTES)
        expected = old.replace(cut.ROUTES, cut.ROUTES + "|assistant/ask").replace(
            cut.OLD_UPSTREAM, cut.NEW_UPSTREAM + "\n        proxy_next_upstream off;\n        proxy_cache off;")
        self.assertEqual(cut.plan_config(old, self.template), expected)

    def test_unreviewed_static_fallback_rejected(self):
        live = self.template.replace(cut.DENY_FALLBACK, cut.STATIC_FALLBACK)
        for variant in (live.replace("/var/www/brain.jamestraynor.co.uk", "/etc"),
                        live.replace("=404;", "/index.html;"),
                        live.replace("index index.html;", "index index.html; autoindex on;"),
                        live.replace("proxy_set_header Authorization $http_authorization;", "")):
            with self.subTest(variant=variant), self.assertRaises(RuntimeError):
                cut.plan_config(variant, self.template)

    def test_unexpected_configs_refused(self):
        for modified in (self.template.replace("TLSv1.2 TLSv1.3","TLSv1.1"),
            self.template.replace("proxy_set_header Authorization $http_authorization;",""),
            self.template+"\nserver { listen 9999; }",
            self.template.replace("127.0.0.1:8787","127.0.0.1:8788")):
            with self.subTest(modified=modified), self.assertRaises(RuntimeError):
                cut.plan_config(modified,self.template)

    def status(self):
        return dict(status="authenticated", model="gpt-6-luna", assistant_available=True, analysis_enabled=False,
            cloud_teacher=dict(manual_only=True,automatic_uploads=False,automatic_analysis_enabled=False),
            budget=dict(cycle=cut.CYCLE,expires_at=1797897600,approved_request_limit=2,approved_requests_remaining=0,
                request_reservation_micro_usd=211000,reserved_upper_bound_micro_usd=102029,monthly_exposure_micro_usd=102029,
                funded_allowance_micro_usd=5000000,configured_spending_limit_micro_usd=5000000,
                configured_ceiling_micro_usd=5000000,monthly_spending_limit_micro_usd=5000000))

    def test_status_exact(self):
        self.assertTrue(cut.status_ok(self.status()))
        for field,value in (("approved_requests_remaining",1),("monthly_exposure_micro_usd",102000),
            ("configured_ceiling_micro_usd",6000000),("cycle","another"),("approved_request_limit",3)):
            d=self.status(); d["budget"][field]=value
            self.assertFalse(cut.status_ok(d))
        d=self.status(); d["analysis_enabled"]=True
        self.assertFalse(cut.status_ok(d))

    def test_verification_no_paid_calls(self):
        with patch.object(cut.Path,"read_text",return_value="a"*64), patch.object(cut,"https_get",
            side_effect=[(200,{"status":"ok"}),(401,{}),(200,self.status()),
                (400,{"error":"invalid_approved_excerpt_or_request_identity"}),(401,{}),(200,self.status())]) as h, patch.object(cut,"ledger") as l:
            cut.verify()
            self.assertEqual(h.call_count,6)
            self.assertEqual(sum(call.kwargs.get("deny_consent",False) for call in h.call_args_list),1)
            l.assert_called_once()
