import io
import json
import os
import sqlite3
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from urllib.error import HTTPError

from budget import Budget
from legacy_socket_client import CYCLE, REQUEST_ID

class LunaOneShotTest(unittest.TestCase):
    def test_one_mocked_provider_call_and_no_replay(self):
        from luna_one_shot import run, verify_state, LUNA_REQUEST_ID, FICTIONAL_MESSAGE
        for failure in (False, True):
            with self.subTest(failure=failure), tempfile.TemporaryDirectory() as folder:
                db = str(Path(folder) / "budget.db")
                token = "a"*64
                old = Budget(db,CYCLE,1797897600,5000000,102000,5000000,
                             clock=lambda:1797550000,monthly_limit=5000000,request_limit=1)
                old.begin_request(REQUEST_ID, "0"*64)
                old.mark_uncertain(REQUEST_ID)
                # Synthetic clock is shared by new Budget instances.
                def create_budget(*args, **kwargs):
                    return Budget(*args, clock=lambda:1797550001, **kwargs)
                env = {"NOVA_CLOUD_TEACHER_MODEL":"gpt-6-luna",
                       "NOVA_CLOUD_REASONING_EFFORT":"none","NOVA_CLOUD_MAX_OUTPUT_TOKENS":"1000",
                       "NOVA_CLOUD_CREDIT_CYCLE":CYCLE,"NOVA_CLOUD_CREDIT_EXPIRY":"1797897600",
                       "NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD":"5000000","NOVA_CLOUD_LIMIT_MICRO_USD":"5000000",
                       "NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD":"5000000","NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD":"5000000",
                       "NOVA_CLOUD_MAX_REQUEST_MICRO_USD":"211000","NOVA_CLOUD_APPROVED_REQUEST_LIMIT":"2",
                       "NOVA_CLOUD_ANALYSIS_APPROVED":"false","NOVA_CLOUD_AUTOMATIC_APPROVED":"false",
                       "NOVA_CLOUD_BUDGET_DB":db}
                new = create_budget(db,CYCLE,1797897600,5000000,211000,5000000,
                                    monthly_limit=5000000,request_limit=2)
                def authenticated(method,path,token_arg=None,data=None):
                    if token_arg is None: return 401,{}
                    return 200,{"model":"gpt-6-luna","analysis_enabled":False,"assistant_available":True,
                                "cloud_teacher":{"manual_only":True,"automatic_uploads":False,"automatic_analysis_enabled":False},
                                "budget":new.status()}
                response = {"status":"completed","model":"gpt-6-luna","service_tier":"default",
                            "tools":[],"output":[{"type":"message","content":[{"type":"output_text","text":"Fictional reply"}]}],
                            "usage":{"input_tokens":100,"output_tokens":20,"total_tokens":120,
                                     "input_tokens_details":{"cached_tokens":0,"cache_write_tokens":0},
                                     "output_tokens_details":{"reasoning_tokens":0}}}
                with patch.dict(os.environ,env,clear=True), patch("server.Budget",side_effect=create_budget), \
                     patch("luna_one_shot.secret",side_effect=lambda name:token if name=="NOVA_CLOUD_TEACHER_TOKEN" else "test-key"), \
                     patch("server.secret",return_value=token), patch("luna_one_shot.request",side_effect=authenticated), \
                     patch("server.build_opener") as opener:
                    if failure:
                        opener.return_value.open.side_effect=HTTPError("https://api.openai.com/v1/responses",429,"secret-error",{},None)
                    else:
                        opener.return_value.open.return_value=io.BytesIO(json.dumps(response).encode())
                    for key,bad in (("NOVA_CLOUD_ANALYSIS_APPROVED","true"),("NOVA_CLOUD_APPROVED_REQUEST_LIMIT","3"),
                                    ("NOVA_CLOUD_CREDIT_CYCLE","reset"),("NOVA_CLOUD_MAX_REQUEST_MICRO_USD","211001"),
                                    ("NOVA_CLOUD_LIMIT_MICRO_USD","5000001")):
                        with patch.dict(os.environ,{key:bad}), self.assertRaises(ValueError):
                            run()
                    opener.return_value.open.assert_not_called()
                    status, result = run()
                    self.assertEqual(status,502 if failure else 200)
                    self.assertEqual(os.environ["NOVA_CLOUD_ANALYSIS_APPROVED"],"false")
                    args=opener.return_value.open.call_args
                    self.assertEqual(json.loads(args.args[0].data)["input"],FICTIONAL_MESSAGE)
                    payload=json.loads(args.args[0].data)
                    self.assertEqual(payload["model"],"gpt-6-luna")
                    self.assertFalse(payload["store"])
                    self.assertEqual(payload["tools"],[])
                    self.assertEqual(payload["reasoning"],{"effort":"none"})
                    self.assertEqual(payload["max_output_tokens"],1000)
                    self.assertEqual(payload["prompt_cache_options"],{"mode":"explicit"})
                    self.assertNotIn("secret-error",json.dumps(result))
                    verify_state("after")
                    with self.assertRaises(ValueError):
                        run()
                    opener.return_value.open.assert_called_once()
                with sqlite3.connect(db) as con:
                    rows=con.execute("SELECT id,state,bound,actual FROM request_reservations ORDER BY id").fetchall()
                self.assertIn((REQUEST_ID,"uncertain",102000,None),rows)
                self.assertIn((LUNA_REQUEST_ID,"uncertain" if failure else "settled",211000,None if failure else 20),rows)
                self.assertEqual(new.status()["approved_requests_remaining"],0)

if __name__=="__main__": unittest.main()
