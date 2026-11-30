"""Assemble an emulator-only candidate and prove the single changed archive entry."""
import pathlib
import sys
import zipfile

publisher, library, destination = map(pathlib.Path, sys.argv[1:])
entry = "jni/x86_64/libtor.so"
with zipfile.ZipFile(publisher) as source:
    names = source.namelist()
    assert names.count(entry) == 1 and len(set(names)) == len(names)
    with zipfile.ZipFile(destination, "w") as output:
        for name in names:
            data = library.read_bytes() if name == entry else source.read(name)
            output.writestr(source.getinfo(name), data)
with zipfile.ZipFile(publisher) as source, zipfile.ZipFile(destination) as result:
    assert source.namelist() == result.namelist()
    assert [n for n in source.namelist() if source.read(n) != result.read(n)] == [entry]
