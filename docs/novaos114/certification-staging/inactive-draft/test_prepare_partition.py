import json
import pathlib
import unittest
import prepare_partition as planner

class PartitionDraftTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.prior = pathlib.Path(__import__('os').environ['NOVAOS_PRIOR_PLAN']).read_bytes()
        cls.record = pathlib.Path('expected-coverage-DRAFT.json').read_bytes()

    def test_exact_prior_and_record_reproduces(self):
        result = planner.plan(self.prior, self.record)
        self.assertEqual(result, json.loads(pathlib.Path('partition-DRAFT.json').read_bytes()))
        self.assertEqual((result['expected_android'],result['expected_jvm'],result['expected_total']), (1743,1404,3147))
        self.assertEqual(result['standalone_cases'],48)

    def test_tampered_prior_refused(self):
        with self.assertRaises(ValueError): planner.plan(self.prior+b' ',self.record)

    def test_tampered_record_refused(self):
        with self.assertRaises(ValueError): planner.plan(self.prior,self.record+b' ')

    def test_duplicate_and_unknown_selectors_refused(self):
        by_class = planner.classes(['example.Test#a','example.Test#b'])
        for selection in [['example.Test','example.Test#a'],['example.Test#c'],['unknown.Test']]:
            with self.assertRaises(ValueError): planner.expansion(selection,by_class)

    def test_duplicate_assignment_refused(self):
        prior = json.loads(self.prior)
        shard=prior['shards'][0]
        shard['work'].append(shard['work'][0])
        shard['estimated_ms']+=shard['work'][0]['weight_ms']
        with self.assertRaises(ValueError): planner.inventory(prior['shards'])

if __name__=='__main__':
    unittest.main()
