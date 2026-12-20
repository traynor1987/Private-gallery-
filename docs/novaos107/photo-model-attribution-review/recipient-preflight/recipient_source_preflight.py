#!/usr/bin/env python3
"""Review-only exact source/notice diagnostic. Never stages or releases assets."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import stat
import tarfile

MAX_ARCHIVE=64*1024*1024
MAX_UNCOMPRESSED=512*1024*1024
MAX_MEMBERS=100000
MAX_NOTICE=8*1024*1024

def require(condition,message):
    if not condition:
        raise ValueError(message)

def checked_relative(name):
    require(isinstance(name,str) and bool(name) and not name.startswith('/') and '\\' not in name, 'Unsafe path')
    require(all(x not in ('','.', '..') for x in name.split('/')), 'Unsafe path')
    return PurePosixPath(name)

def opened_file(path,max_bytes):
    path=Path(path)
    require(not path.is_symlink(),'Symlink input refused')
    fd=os.open(path,os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    try:
        s=os.fstat(fd)
        require(stat.S_ISREG(s.st_mode) and 0<s.st_size<=max_bytes,'Wrong input type or size')
        return os.fdopen(fd,'rb')
    except BaseException:
        os.close(fd)
        raise

def verify_notice(root,relative,expected):
    path=Path(root)
    require(path.is_dir() and not path.is_symlink(),'Unsafe source root')
    for component in checked_relative(relative).parts:
        path=path/component
        require(not path.is_symlink(),'Symlink notice path refused')
    with opened_file(path,MAX_NOTICE) as f:
        actual=hashlib.file_digest(f,'sha256').hexdigest()
    require(actual==expected,'Notice SHA-256 mismatch: '+relative)
    return actual

def verify_archive(path,sha256,sha512,root_name,copying):
    require(checked_relative(root_name).parts==(root_name,), 'Invalid archive root')
    result={}
    with opened_file(path,MAX_ARCHIVE) as f:
        h256=hashlib.sha256(); h512=hashlib.sha512()
        while chunk:=f.read(1024*1024):
            h256.update(chunk); h512.update(chunk)
        require(h256.hexdigest()==sha256 and h512.hexdigest()==sha512,'Exact source archive digest mismatch')
        f.seek(0)
        seen=set(); verified={}; regular=links=total=0
        with tarfile.open(fileobj=f,mode='r:gz') as archive:
            for member in archive:
                name=member.name.rstrip('/') if member.isdir() else member.name
                parts=checked_relative(name).parts
                require(parts[0]==root_name,'Archive outside expected pinned source root')
                require(name not in seen,'Duplicate archive member')
                seen.add(name)
                require(len(seen)<=MAX_MEMBERS,'Archive member ceiling exceeded')
                require(len(parts)>1 or member.isdir(),'Source root must be a directory')
                require(member.size>=0,'Invalid member size')
                if member.isdir(): continue
                if member.issym() or member.islnk():
                    target=checked_relative(member.linkname).parts
                    if member.islnk():
                        require(target[0]==root_name,'Hardlink outside pinned source root')
                    links+=1
                    continue
                require(member.isfile(),'Unsupported archive member type')
                regular+=1
                total+=member.size
                require(total<=MAX_UNCOMPRESSED,'Archive expanded size ceiling exceeded')
                if len(parts)==2 and parts[1] in copying:
                    require(member.size<=MAX_NOTICE,'COPYING size ceiling exceeded')
                    stream=archive.extractfile(member)
                    require(stream is not None,'Missing COPYING stream')
                    with stream:
                        digest=hashlib.file_digest(stream,'sha256').hexdigest()
                    require(digest==copying[parts[1]],'COPYING bytes mismatch: '+parts[1])
                    verified[parts[1]]=digest
        require(verified==copying,'Incomplete exact COPYING inventory')
        result={'archive_sha256':sha256,'archive_sha512':sha512,'archive_bytes':os.fstat(f.fileno()).st_size,
                'archive_member_count':len(seen),'regular_file_count':regular,'link_count':links,
                'regular_source_bytes':total,'copying_sha256':verified}
    return result

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archive',type=Path,required=True)
    parser.add_argument('--candidate-source',type=Path,required=True)
    parser.add_argument('--review-source',type=Path,required=True)
    args=parser.parse_args()
    pins=json.loads(Path(__file__).with_name('recipient_preflight_pins.json').read_text(encoding='utf-8'))
    evidence={}
    for key,root in [('candidate_notices',args.candidate_source),('supplemental_notices',args.review_source)]:
        evidence[key]={n:verify_notice(root,item['path'],item['sha256']) for n,item in pins[key].items()}
    source=pins['eigen_source']
    evidence['eigen_source']=verify_archive(args.archive,source['sha256'],source['sha512'],source['root'],source['copying'])
    evidence.update({'schema':1,'scope':'PRIVATE_RECIPIENT_SOURCE_NOTICE_PREFLIGHT_ONLY',
        'release_admitted':False,'source_bundle_retained':False,'recipient_access_established':False,
        'redistribution_obligations_approved':False,'physical_accuracy_verified':False,
        'candidate_notice_source_commit':pins['candidate_notice_source_commit'],
        'supplemental_notice_source_commit':pins['supplemental_notice_source_commit'],
        'remaining':['Actual final owned runtime and final notice disposition',
                     'Recipient source route and covered modifications disposition',
                     'Independent weight/graph/tool attribution disposition',
                     'Physical owner-device acceptance in authorized private diagnostic route']})
    print(json.dumps(evidence,indent=2,sort_keys=True))

if __name__=='__main__':main()
