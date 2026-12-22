"""Inactive Build107 review components. These checks do not authorize certification."""
import hashlib
import xml.etree.ElementTree as ET

ANDROID="{http://schemas.android.com/apk/res/android}"
TOOLS="{http://schemas.android.com/tools}"
BASELINE="c043f704f42d86ba4993eef914b2c333ad1533ac"
FILES=("main","release","debug","rehearsalEdition")
PERMISSIONS=("READ_SMS","SEND_SMS","RECEIVE_SMS","RECEIVE_MMS","RECEIVE_WAP_PUSH","READ_CELL_BROADCASTS","READ_PHONE_STATE")
COMPONENTS={
 "activity":(".launcher.NativeSmsEntryActivity",),
 "service":(".core.messaging.NativeSmsQuickReplyService",".core.companion.CompanionOutsideService"),
 "receiver":(".core.messaging.NativeSmsDeliveryReceiver",".core.messaging.NativeMmsNoticeReceiver",
             ".core.messaging.NativeMessagingRoleChangeReceiver"),
 "provider":(".core.messaging.NativeMmsPduProvider",),
}


def require(condition,message):
    if not condition:raise ValueError(message)


def normalized(node):
    return node.tag,node.attrib,(node.text or "").strip(),tuple(map(normalized,node))


def remove(parent,expected):
    matches=[child for child in parent if normalized(child)==normalized(expected)]
    require(len(matches)==1,"Expected exactly one reviewed declaration: "+str(expected.attrib))
    parent.remove(matches[0])


def verify(old,new):
    require(set(old)==set(new)==set(FILES),"Exact source manifest inventory required")
    for side in (old,new):
        require(all(type(raw) is bytes and 0<len(raw)<1000000 and b"<!DOCTYPE" not in raw.upper()
                    for raw in side.values()),"Unsafe source manifest input")
    for variant in ("release","debug"):
        require(old[variant]==new[variant],variant+" manifest changed")
    root=ET.fromstring(new["main"])
    companion=ET.Element("service",{
      ANDROID+"name":".core.companion.CompanionOutsideService",
      ANDROID+"exported":"false",ANDROID+"stopWithTask":"true",ANDROID+"foregroundServiceType":"specialUse"})
    ET.SubElement(companion,"property",{
      ANDROID+"name":"android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE",
      ANDROID+"value":"Explicit temporary floating Nova shortcut in selected media apps"})
    remove(root.find("application"),companion)
    require(normalized(root)==normalized(ET.fromstring(old["main"])),"Unreviewed main source manifest delta")
    rehearsal=ET.fromstring(new["rehearsalEdition"])
    # Exact V23 lint declaration, expressly optional (no telephony capability added).
    remove(rehearsal,ET.Element("uses-feature",{ANDROID+"name":"android.hardware.telephony",ANDROID+"required":"false"}))
    def marker(tag,name):
        return ET.Element(tag,{ANDROID+"name":name,TOOLS+"node":"remove"})
    for permission in PERMISSIONS:
        remove(rehearsal,marker("uses-permission","android.permission."+permission))
    for tag,names in COMPONENTS.items():
        for name in names:remove(rehearsal.find("application"),marker(tag,name))
    require(normalized(rehearsal)==normalized(ET.fromstring(old["rehearsalEdition"])),
            "Unreviewed restricted source overlay delta")
    return {"scope":"SOURCE_MANIFEST_STRUCTURE_ONLY_NOT_EFFECTIVE_APK_OR_CERTIFICATION",
            "main_delta":"One nonexported stopWithTask companion service, no new declared permissions",
            "unchanged_variants":["release","debug"],"rehearsal_optional_telephony":True,"rehearsal_removed_permissions":list(PERMISSIONS),
            "rehearsal_removed_components":COMPONENTS,
            "old_sha256":{k:hashlib.sha256(v).hexdigest() for k,v in old.items()},
            "new_sha256":{k:hashlib.sha256(v).hexdigest() for k,v in new.items()}}


PACKAGE = "uk.co.traynor.privategallery"
PROTECTED_PATHS = (
    "app/src/main/java/uk/co/traynor/privategallery/core/browser",
    "app/src/main/java/uk/co/traynor/privategallery/core/vpn",
    "app/libs", "gradle", "gradle.properties", "gradlew", "gradlew.bat",
    "app/src/debug/AndroidManifest.xml",
)
SMS_SIGNATURE_PERMISSIONS = {
    ".core.messaging.NativeSmsDeliveryReceiver": "android.permission.BROADCAST_SMS",
    ".core.messaging.NativeMmsNoticeReceiver": "android.permission.BROADCAST_WAP_PUSH",
    ".core.messaging.NativeSmsQuickReplyService": "android.permission.SEND_RESPOND_VIA_MESSAGE",
}


def verify_frozen_source(repo, scope, git):
    """Actual Git content comparison, not an asserted PASS or opaque digest."""
    product = scope["product_source"]
    require(scope["baseline_source"] == BASELINE, "Unexpected Build106 baseline")
    require(git(repo, "rev-parse", f"{BASELINE}^{{tree}}", f"{product}^{{tree}}").decode().splitlines()
            == [scope["baseline_tree"], scope["product_tree"]], "Unreviewed source identities")
    require(git(repo, "merge-base", BASELINE, product).decode().strip() == BASELINE,
            "Not descended from preserved Build106")
    require(not git(repo, "diff", "--name-only", BASELINE, product, "--", *PROTECTED_PATHS),
            "Inherited browser/VPN, dependencies, wrappers or debug declarations changed")
    manifests = lambda source: {v: git(repo, "show", f"{source}:app/src/{v}/AndroidManifest.xml") for v in FILES}
    old, new = manifests(BASELINE), manifests(product)
    result = verify(old, new)
    release = ET.fromstring(new["release"]).find("application")
    require(release is not None and len(release) > 0
            and all(node.get(ANDROID + "enabled") == "false" for node in release),
            "Release SMS-role components must start disabled")
    for name, permission in SMS_SIGNATURE_PERMISSIONS.items():
        nodes = [node for node in release if node.get(ANDROID + "name") == name]
        require(len(nodes) == 1 and nodes[0].get(ANDROID+"permission") == permission,
                "Missing signature-protected SMS role component")
    return {**result, "product_source":product, "product_tree":scope["product_tree"],
            "baseline_source":BASELINE, "baseline_tree":scope["baseline_tree"],
            "unchanged_protected_paths":list(PROTECTED_PATHS)}


def verify_effective_manifest(raw, *, rehearsal):
    """Check critical manifest protections against actual decoded APK XML.

    This is only a subcheck: it does not claim full merged declaration inventory,
    execution behavior, signing provenance, or an authenticated preview.
    """
    require(type(raw) is bytes and 0 < len(raw) < 2_000_000 and b"<!DOCTYPE" not in raw.upper(),
            "Unsafe effective manifest input")
    root = ET.fromstring(raw)
    require(root.tag == "manifest" and root.get("package") == PACKAGE + (".testedition" if rehearsal else "")
            and root.get(ANDROID+"versionCode") == "107"
            and root.get(ANDROID+"versionName") == ("2.6.0-Test-Edition" if rehearsal else "2.6.0"),
            "Unexpected effective APK identity")
    apps = root.findall("application")
    require(len(apps)==1 and apps[0].get(ANDROID+"debuggable", "false") == "false",
            "Expected exactly one nondebuggable application")
    app=apps[0]
    def full(name):
        return PACKAGE+name if name.startswith(".") else name
    permission_rows=[n.get(ANDROID+"name") for n in root if n.tag.startswith("uses-permission")]
    nodes={}
    for n in app:
        if n.tag in {"activity","activity-alias","service","receiver","provider"}:
            name=n.get(ANDROID+"name")
            require(bool(name), "Unnamed effective component")
            key=full(name)
            require(key not in nodes, "Duplicate effective component")
            nodes[key]=n
    role_names={full(n) for group in COMPONENTS.values() for n in group}
    companion=full(".core.companion.CompanionOutsideService")
    if rehearsal:
        require(not set(permission_rows).intersection({"android.permission."+p for p in PERMISSIONS}),
                "Test Edition reintroduces restricted permission")
        require(not set(nodes).intersection(role_names), "Test Edition reintroduces role/companion component")
    else:
        require(role_names <= set(nodes), "Release role/companion declaration missing")
        for name in role_names-{companion}:
            require(nodes[name].get(ANDROID+"enabled")=="false", "Release role component not disabled")
        for name, permission in SMS_SIGNATURE_PERMISSIONS.items():
            require(nodes[full(name)].get(ANDROID+"permission")==permission,
                    "Effective signature-protected SMS permission missing")
        c=nodes[companion]
        require(c.tag=="service" and c.get(ANDROID+"exported")=="false"
                and c.get(ANDROID+"stopWithTask")=="true"
                and c.get(ANDROID+"foregroundServiceType") in ("specialUse","0x40000000"),
                "Floating Nova companion service exposure changed")
    return {"manifest_sha256":hashlib.sha256(raw).hexdigest(),"package":root.get("package"),"rehearsal":rehearsal}


def verify_actual_preview_package(repo, scope, apk, receipt, *, rehearsal, apkanalyzer):
    """Read actual APK bytes with canonical package verifier and Android decoder.

    Call only after independent preview provenance checks. Never emits a full
    scope/preview PASS, uploads APKs, or signs them.
    """
    import subprocess
    from pathlib import Path
    from novaos_build107_package_receipt import from_reviewed_checkout
    apk, receipt = Path(apk), Path(receipt)
    result = from_reviewed_checkout(repo, apk, receipt, scope)
    decoded = subprocess.run([str(apkanalyzer),"manifest","print",str(apk)], check=True,
                             capture_output=True, timeout=120).stdout
    effective = verify_effective_manifest(decoded,rehearsal=rehearsal)
    with apk.open("rb") as handle:
        digest = hashlib.file_digest(handle,"sha256").hexdigest()
    require(digest==result["apk_sha256"], "APK changed while decoding effective manifest")
    return {"package_receipt":result,"critical_effective_manifest":effective}
