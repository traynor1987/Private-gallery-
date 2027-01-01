import unittest
import novaos_build113_readonly_preflight as p
def example():
 rows=[{"shard":n,"attempt":a,"artifact_id":aid,"artifact_digest":"sha256:"+d} for n,(a,aid,d) in p.PINS.items()]
 rows.append({"shard":2,"attempt":3,"artifact_id":999,"artifact_digest":"sha256:"+"a"*64})
 return {"schema":1,"decision":"PASS","attempt":3,"product_source":p.PRODUCT,"product_tree":p.TREE,
 "android_cases":1735,"jvm_cases":1362,"prepare":{"artifact_id":18398575785,
 "artifact_digest":"sha256:0850220e58e565a76f6560e6f60130975fa776dea2f819c223f0e364cfe3fbe4"},"shards":rows}
class Test(unittest.TestCase):
 def test_valid(self): self.assertEqual(len(p.validate_aggregate(example())),8)
 def test_bad(self):
  for key,value in (("decision","FAIL"),("attempt",2),("product_source","bad"),("android_cases",1734),("jvm_cases",1361)):
   a=example();a[key]=value
   with self.assertRaises(ValueError): p.validate_aggregate(a)
 def test_preserve(self):
  a=example();a["shards"][0]["artifact_id"]=123
  with self.assertRaises(ValueError): p.validate_aggregate(a)
 def test_wrong_retry(self):
  a=example();a["shards"][-1]["attempt"]=2
  with self.assertRaises(ValueError): p.validate_aggregate(a)
 def test_missing(self):
  a=example();a["shards"].pop()
  with self.assertRaises(ValueError): p.validate_aggregate(a)
if __name__=="__main__":unittest.main()

