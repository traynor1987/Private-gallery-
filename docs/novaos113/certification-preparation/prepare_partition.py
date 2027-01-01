#!/usr/bin/env python3
"""Inactive planning only: retain the reviewed Build 112 batches and plan exact Build 113 additions.
Does not discover an APK, admit evidence, authorize a workflow, or produce a formal run plan.
"""
import argparse
from collections import defaultdict
from copy import deepcopy
import hashlib
import json
from pathlib import Path

PRIOR = 'd0142b5589ee1f4c1883ee6ab78efe0acd852021a6c2ec56fedf3dc05dd9b921'
RECORD = '6527af3fa16ad995a38caaf425521ac76cd73c0efc8fc38a8051b1dd166877b0'
PRODUCT = '13d4b78edb06244cdb654b8061a9ac16323f5fd9'
TREE = '29cda9f4fa685f9a3411fb7c51c04c6de0e3140f'


def need(ok, message):
    if not ok:
        raise ValueError(message)


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def unique(pairs):
    result = {}
    for key, val in pairs:
        need(key not in result, 'Duplicate JSON key: '+key)
        result[key] = val
    return result


def classes(cases):
    result = defaultdict(set)
    for case in cases:
        need(case.count('#')==1, 'Malformed case identity')
        result[case.split('#')[0]].add(case)
    return result


def expansion(selections, by_class):
    seen = set()
    for row in selections:
        for selector in row.split(','):
            members = {selector} if '#' in selector else by_class.get(selector, set())
            need(members and not seen.intersection(members), 'Empty or repeated selector: '+selector)
            need(all(x in by_class.get(x.split('#')[0],set()) for x in members), 'Unknown exact selector')
            seen.update(members)
    return seen


def inventory(shards):
    seen = {}
    need([s['shard'] for s in shards]==list(range(1,9)), 'Eight ordered shards required')
    for shard in shards:
        need(shard['work'] and shard['estimated_ms']==sum(w['weight_ms'] for w in shard['work']), 'Invalid shard weights')
        for unit in shard['work']:
            need(unit['cases'] and len(unit['cases'])==len(set(unit['cases'])), 'Empty/repeated batch')
            for case in unit['cases']:
                need(case not in seen,'Duplicate assignment: '+case)
                seen[case]=unit['fixture']
    return seen


def plan(prior_raw, record_raw):
    need(sha(prior_raw)==PRIOR and sha(record_raw)==RECORD, 'Unreviewed original plan or coverage record')
    old=json.loads(prior_raw,object_pairs_hook=unique)
    record=json.loads(record_raw,object_pairs_hook=unique)
    p=record['prior']
    need((old['source'],old['tree'],old['product_source'],old['product_tree'],old['run_id'])==(p['source'],p['tree'],p['product_source'],p['product_tree'],p['run']), 'Prior plan identity differs')
    old_a=inventory(old['shards']); old_j=set(old['jvm_cases'])
    need(len(old_a)==1729 and len(old_j)==len(old['jvm_cases'])==1346, 'Prior exact inventory differs')
    add_a=set(record['new_android']); add_j=set(record['new_jvm'])
    need(len(add_a)==6 and len(add_j)==16 and not add_a.intersection(old_a) and not add_j.intersection(old_j), 'Draft additions differ')
    all_a=set(old_a)|add_a; all_j=old_j|add_j
    old_classes=classes(old_a); new_classes=classes(all_a)
    new_class_names={x.split('#')[0] for x in add_a}
    shards=deepcopy(old['shards']); rewrites=[]
    for shard in shards:
        for unit in shard['work']:
            if unit['fixture'] is not None:
                # Never change the existing fixed fixture maps or case inventory.
                need(not any(c.split('#')[0] in new_class_names for c in unit['cases']), 'New case shares an existing fixture class; independent review required')
                continue
            need(expansion(unit['selections'],old_classes)==set(unit['cases']), 'Prior selection is not exact')
            replacements=[]
            for selection in unit['selections']:
                tokens=[]
                for token in selection.split(','):
                    if token in new_class_names:
                        exact=sorted(old_classes[token]); need(exact, 'Unexpected class selector')
                        tokens.extend(exact)
                        rewrites.append({'shard':shard['shard'],'class':token,'retained_exact_methods':exact})
                    else: tokens.append(token)
                replacements.append(','.join(tokens))
            unit['selections']=replacements
            need(expansion(unit['selections'],new_classes)==set(unit['cases']), 'New discovery would change retained batch membership')
    # Prior planner assumes 12s new case + 12s fresh batch overhead. Allow 60s
    # for populated benchmark (last connected invocation took 52s on earlier source).
    new_work=[]
    for case in add_a:
        weight=60_000 if 'WhatsUpPerformance113Test#' in case else 24_000
        new_work.append({'cases':[case],'fixture':None,'selections':[case],'weight_ms':weight})
    additions=[]
    for unit in sorted(new_work,key=lambda w:(-w['weight_ms'],w['cases'][0])):
        shard=min(shards,key=lambda s:(s['estimated_ms'],s['shard']))
        shard['work'].append(unit);shard['estimated_ms']+=unit['weight_ms']
        additions.append({'shard':shard['shard'],'case':unit['cases'][0],'estimated_ms':unit['weight_ms']})
    after=inventory(shards)
    need(set(after)==all_a and all(after[k]==v for k,v in old_a.items()), 'Coverage or fixture regression')
    # Every old work unit keeps its shard, membership, fixture and timing; only
    # overlapping class-level selectors may be expanded to prior exact methods.
    for before,now in zip(old['shards'],shards):
        for a,b in zip(before['work'],now['work']):
            need({k:v for k,v in a.items() if k!='selections'}=={k:v for k,v in b.items() if k!='selections'}, 'Retained batch changed')
            if a['fixture'] is not None: need(a==b,'Fixture changed')
    standalone=set(record['prior_standalone_android'])|add_a
    standalone|={c for c in old_a if c.split('#')[0] in record['prior_standalone_classes']}
    work=[w for s in shards for w in s['work']]
    for case in standalone:
        hits=[w for w in work if case in w['cases']]
        need(len(hits)==1 and hits[0]['fixture'] is None and hits[0]['cases']==hits[0]['selections']==[case], 'Fresh standalone boundary changed: '+case)
    for w in work:
        if w['fixture'] is None: need(expansion(w['selections'],new_classes)==set(w['cases']), 'Batch selectors not exact')
    focused=set(record['candidate_focused_android'])
    need(len(focused)==157 and focused<=all_a,'Focused coverage differs')
    return {'schema':'novaos113-inactive-partition-draft-v1','status':'PLANNING_ONLY_NOT_COMPILED_DISCOVERY_NOT_CERTIFICATION',
            'product_source':PRODUCT,'product_tree':TREE,'prior_plan_sha256':PRIOR,'coverage_record_sha256':RECORD,
            'prior_run':p['run'],'prior_mixed_admission_run':p['mixed_admission_run'],
            'expected_android':len(all_a),'expected_jvm':len(all_j),'expected_total':len(all_a)+len(all_j),
            'focused_cases':len(focused),'standalone_cases':len(standalone),'rewritten_selectors':rewrites,'new_isolated_cases':additions,
            'estimate_note':'Prior Build 112 estimates retained, not measured Build 113 shard times; new case 24s, populated benchmark 60s based on earlier 52s connected invocation. JVM runs in preparation, not per shard.',
            'jvm_case_identities':sorted(all_j),'shards':shards}


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('prior_plan',type=Path);parser.add_argument('coverage_record',type=Path);parser.add_argument('new_output',type=Path)
    args=parser.parse_args()
    output=plan(args.prior_plan.read_bytes(),args.coverage_record.read_bytes())
    with args.new_output.open('x') as f: json.dump(output,f,sort_keys=True,separators=(',',':'));f.write('\n')
    print(json.dumps({k:v for k,v in output.items() if k not in ('jvm_case_identities','shards')},indent=2))
    print('Shard allocations:',[(s['shard'],sum(len(w['cases']) for w in s['work']),s['estimated_ms']) for s in output['shards']])
