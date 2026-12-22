"""Review-only Build106 -> V23 source-manifest boundary check, not effective APK."""
import hashlib
import xml.etree.ElementTree as ET

ANDROID="{http://schemas.android.com/apk/res/android}"
TOOLS="{http://schemas.android.com/tools}"
BASELINE="c043f704f42d86ba4993eef914b2c333ad1533ac"
PRODUCT="45bfd6d3bd332e8a409dfa043df01da1d93296b7"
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
    # V23 lint correction: telephony is expressly optional, not an added capability.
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
