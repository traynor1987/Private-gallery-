#!/usr/bin/env bash
# A separate coordinate in a runner-private repository. Only debug configurations select it.
set -euo pipefail
input="$RUNNER_TEMP/candidate-input"
cd "$input"
sha256sum -c candidate-provenance-first/dependency.sha256
cmp candidate-provenance-{first,second}/dependency.sha256
cmp candidate-provenance-{first,second}/libtor-x86_64.sha256
repo="$RUNNER_TEMP/emulator-only-maven"
dir="$repo/test/novaos/tor-control-candidate/1"
mkdir -p "$dir"
cp tor-candidate.aar "$dir/tor-control-candidate-1.aar"
echo "TOR_REVIEW_MAVEN=$repo" >> "$GITHUB_ENV"
python3 - "$dir" <<'PY'
import hashlib, json, pathlib, sys, urllib.request
out = pathlib.Path(sys.argv[1])
url = 'https://raw.githubusercontent.com/guardianproject/gpmaven/5fdb8dbcfe98d1b7e027e2f99bc086709870b005/info/guardianproject/tor-android/0.4.9.14/tor-android-0.4.9.14.module'
data = urllib.request.urlopen(url, timeout=30).read()
assert hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest() == '3e246f255ba5ba6640b0592abb3c97573d1a164a'
m = json.loads(data)
m['component'].update(group='test.novaos',module='tor-control-candidate',version='1')
name = 'tor-control-candidate-1.aar'
aar = (out / name).read_bytes()
m['variants'] = [v for v in m['variants'] if any(f['name'].endswith('.aar') for f in v.get('files', []))]
assert len(m['variants']) == 2
for v in m['variants']:
    v['files'] = [dict(name=name,url=name,size=len(aar),**{h:hashlib.new(h,aar).hexdigest() for h in ('md5','sha1','sha256','sha512')})]
(out/'tor-control-candidate-1.module').write_text(json.dumps(m))
PY
init="${GRADLE_USER_HOME:-$HOME/.gradle}/init.d"
mkdir -p "$init"
cat > "$init/tor-emulator-review.gradle" <<'GRADLE'
settingsEvaluated { s ->
    s.dependencyResolutionManagement.repositories.exclusiveContent {
        forRepository {
            s.dependencyResolutionManagement.repositories.maven {
                url = new File(System.getenv('TOR_REVIEW_MAVEN')).toURI()
                metadataSources { gradleMetadata() }
            }
        }
        filter { includeModule('test.novaos', 'tor-control-candidate') }
    }
}
allprojects { p ->
    if (p.path == ':app') {
        p.configurations.configureEach { cfg ->
            if (cfg.name.toLowerCase(java.util.Locale.ROOT).contains('debug')) {
                cfg.resolutionStrategy.dependencySubstitution {
                    substitute(module('info.guardianproject:tor-android:0.4.9.14')).using(module('test.novaos:tor-control-candidate:1'))
                }
            }
        }
        p.tasks.register('resolvePublisherTorReference') {
            doLast {
                def deps = p.configurations.detachedConfiguration(p.dependencies.create('info.guardianproject:tor-android:0.4.9.14@aar'))
                println("Unmodified publisher reference: " + deps.singleFile)
            }
        }
    }
}
GRADLE
