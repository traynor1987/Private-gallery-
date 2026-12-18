import copy
import json
import unittest
from unittest.mock import patch, call
import legacy_manual_activation as m
import test_legacy_https_cutover as cut_tests

class ManualActivationTests(unittest.TestCase):
    def base(self):
        return {"services":{"teacher":{"environment":dict(m.EXPECTED,
                NOVA_CLOUD_ANALYSIS_APPROVED="false",NOVA_CLOUD_APPROVED_REQUEST_LIMIT="2"),
                "read_only":True,"ports":[]}}}

    def target(self,paid):
        base = self.base()
        base["services"]["teacher"]["environment"].update(NOVA_CLOUD_ANALYSIS_APPROVED=str(paid).lower(),
            NOVA_CLOUD_APPROVED_REQUEST_LIMIT="22")
        return base

    def test_allowance_exact(self):
        p=m.plan()
        self.assertEqual(p["maximum_exposure_if_all_new_requests_uncertain_micro_usd"],4322029)
        self.assertLess(p["maximum_exposure_if_all_new_requests_uncertain_micro_usd"],p["ceiling_micro_usd"])
        self.assertFalse(p["automatic_analysis"])
        self.assertFalse(p["paid_probe"])

    def test_config_changes_only_two_values(self):
        m.expected_config(self.base(),self.target(True),True)
        m.expected_config(self.base(),self.target(False),False)
        for change in ({"NOVA_CLOUD_AUTOMATIC_APPROVED":"true"},
                       {"NOVA_CLOUD_CREDIT_CYCLE":"new"},
                       {"NOVA_CLOUD_APPROVED_REQUEST_LIMIT":"23"},
                       {"NOVA_CLOUD_CREDIT_EXPIRY":"1800000000"}):
            target=self.target(True)
            target["services"]["teacher"]["environment"].update(change)
            with self.assertRaises(RuntimeError):
                m.expected_config(self.base(),target,True)
        target=self.target(True)
        target["services"]["teacher"]["ports"]=["8787:8787"]
        with self.assertRaises(RuntimeError):
            m.expected_config(self.base(),target,True)

    def status(self):
        d=cut_tests.CutoverTests().status()
        d["analysis_enabled"]=True
        d["budget"].update(approved_request_limit=22,approved_requests_remaining=20,expired=False,paid_requests_halted=False)
        return d

    def test_status_retains_funding_and_consent(self):
        self.assertTrue(m.status_valid(self.status(),True,22))
        for key,value in (("approved_requests_remaining",21),("reserved_upper_bound_micro_usd",0),
                          ("expired",True),("paid_requests_halted",True),("approved_request_limit",23)):
            d=self.status()
            d["budget"][key]=value
            self.assertFalse(m.status_valid(d,True,22))

    def test_no_paid_probe(self):
        d=self.status()
        with patch.object(m.Path,"read_text",return_value="a"*64), patch.object(m.cut,"https_get",
                 side_effect=[(401,{}),(200,d),(200,d),(400,{"error":"invalid_approved_excerpt_or_request_identity"})]) as h, patch.object(m,"verify_original_reservations"):
            m.verify_https(True,22)
            self.assertEqual(h.call_count,4)
            self.assertEqual(sum(c.kwargs.get("deny_consent",False) for c in h.call_args_list),1)

    def test_activation_failure_disables(self):
        with patch.object(m.time,"time",return_value=m.EXPIRY-1),patch.object(m,"verify_site"),patch.object(m,"runtime",return_value=self.base()["services"]["teacher"]["environment"]),patch.object(m.cut,"ledger"),patch.object(m,"check_funded_window"),patch.object(m,"resolved",side_effect=[self.base(),self.target(True),self.target(False)]),patch.object(m,"recreate"),patch.object(m,"verify_https",side_effect=RuntimeError("bad TLS")),patch.object(m,"disabled") as off:
            with self.assertRaisesRegex(RuntimeError,"Activation failed"):
                m.activate()
            off.assert_called_once_with()

    def test_expired_never_recreates(self):
        with patch.object(m.time,"time",return_value=m.EXPIRY),patch.object(m,"recreate") as r:
            with self.assertRaises(RuntimeError):
                m.activate()
            r.assert_not_called()

    def test_disable_preserves_count(self):
        with patch.object(m.cut,"docker_info",return_value={"State":{"Running":True}}),patch.object(m.cut,"run"),patch.object(m,"recreate") as r,patch.object(m,"runtime"),patch.object(m,"verify_https"),patch.object(m,"resolved",side_effect=[self.base(),self.target(False)]):
            m.disabled(manual=False)
            m.disabled(manual=True)
            self.assertEqual(r.call_args_list,[call(False,False),call(False,True)])
