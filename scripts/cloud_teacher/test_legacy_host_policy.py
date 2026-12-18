import copy
import pathlib
import subprocess
import unittest
from legacy_config_check import validate

class LegacyPolicy(unittest.TestCase):
    def test_host_matrix(self):
        for mode, host, engine, expected in (
            ("legacy","ubuntu:24.10","27.5.1",0),
            ("legacy","ubuntu:24.10","27.5.0",1),
            ("legacy","ubuntu:24.10","28.0.1",0),
            ("production","ubuntu:24.10","28.0.1",1),
            ("production","ubuntu:24.04","27.5.1",1),
            ("production","ubuntu:24.04","28.0.1",0),
            ("staging","ubuntu:24.10","27.5.1",1),
            ("staging","ubuntu:24.10","28.0.1",0),
            ("legacy","ubuntu:24.10","unknown",1),
        ):
            with self.subTest(mode=mode, host=host, engine=engine):
                result=subprocess.run(["bash","-c",'source ./host-policy.sh; require_host "$@"',"test",mode,host,engine],cwd=pathlib.Path(__file__).parent,capture_output=True)
                self.assertEqual(result.returncode,expected)
    def test_disabled_and_paid_validation(self):
        env={"NOVA_CLOUD_BIND":"127.0.0.1","NOVA_CLOUD_AUTOMATIC_APPROVED":"false","NOVA_CLOUD_ANALYSIS_APPROVED":"false"}
        doc={"services":{"teacher":{"environment":env}}}
        validate(doc)
        env.update(NOVA_CLOUD_ANALYSIS_APPROVED="true",NOVA_CLOUD_CREDIT_CYCLE="test",NOVA_CLOUD_APPROVED_REQUEST_LIMIT="1",NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD="5000000",NOVA_CLOUD_LIMIT_MICRO_USD="5000000",NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD="5000000",NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD="5000000")
        validate(doc)
        for key,value in (("NOVA_CLOUD_APPROVED_REQUEST_LIMIT","2"),("NOVA_CLOUD_LIMIT_MICRO_USD","5000001"),("NOVA_CLOUD_AUTOMATIC_APPROVED","true"),("NOVA_CLOUD_BIND","0.0.0.0"),("NOVA_CLOUD_CREDIT_CYCLE","")):
            bad=copy.deepcopy(doc);bad["services"]["teacher"]["environment"][key]=value
            with self.assertRaises(ValueError): validate(bad)
        for key,value in (("ports",[8787]),("network_mode","host")):
            bad=copy.deepcopy(doc);bad["services"]["teacher"][key]=value
            with self.assertRaises(ValueError): validate(bad)

if __name__ == "__main__":
    unittest.main()
