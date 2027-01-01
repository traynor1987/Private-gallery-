package uk.co.traynor.privategallery.core.backup

import uk.co.traynor.privategallery.core.home2.NovaCoreAppBackup
import uk.co.traynor.privategallery.novaos2.HealthRecordStore

internal object BackupPolicy {
 val preferences=setOf("nova_preview_v1","nova_mind_v1","nova_shell_v1","nova_widgets_v1","nova_arcade_v1","nova_calculator_v1")
 const val MAX_CURRENT_READER = 8
 const val WORKSPACE_PREFERENCES = "nova-private-workspace-appearance"
 const val LAUNCHER_LAYOUT_ENTRY = "launcher-layout"
 const val DESKTOP_LAYOUT_ENTRY = "desktop-layout"
 const val NOVA_MEMORY_ENTRY = "nova-message-memory"
 const val NOVA_CONVERSATION_ENTRY = "nova-launcher-conversation"
 const val HEALTH_ENTRY = "preferences:${HealthRecordStore.NAMESPACE}"
 fun preferencesFor(owner:String)=when(owner) {
  "primary"->preferences+NovaCoreAppBackup.namespaces+HealthRecordStore.NAMESPACE+WORKSPACE_PREFERENCES
  "hidden"->preferences+NovaCoreAppBackup.namespaces+WORKSPACE_PREFERENCES
  else->error("Unsupported Space")
 }
 fun exportPreferencesFor(owner: String, includeHealth: Boolean): Set<String> {
  require(!includeHealth || owner == "primary")
  val supported = preferencesFor(owner)
  return if (includeHealth) supported else supported - HealthRecordStore.NAMESPACE
 }
 fun allowed(name:String,owner:String="primary")=name in preferencesFor(owner)
 fun readerFor(entries: Set<String>,owner:String="primary",expandedConversation:Boolean=false): Int = when {
  NOVA_CONVERSATION_ENTRY in entries -> { require(owner=="primary"); if(expandedConversation) 8 else 7 }
  NOVA_MEMORY_ENTRY in entries -> { require(owner=="primary"); 6 }
  DESKTOP_LAYOUT_ENTRY in entries -> 5
  LAUNCHER_LAYOUT_ENTRY in entries || "preferences:$WORKSPACE_PREFERENCES" in entries -> 4
  owner=="hidden" && entries.any { it.startsWith("preferences:") && it.removePrefix("preferences:") in NovaCoreAppBackup.namespaces } -> 4
  HEALTH_ENTRY in entries -> 3
  entries.any { it.startsWith("preferences:") && it.removePrefix("preferences:") in NovaCoreAppBackup.namespaces } -> 2
  else -> 1
 }
 fun minimumVersion(reader:Int)=when(reader){1->"1.7.11.6";2->"1.7.38.7";3->"2.4.0";4,5->"2.5.0";6->"2.6.5";7->"2.6.6";8->"2.6.7";else->error("Unsupported backup reader")}
 fun maximumVersion(reader:Int)=when(reader){1,2->"1.7.*";3,4,5,6,7,8->"2.*";else->error("Unsupported backup reader")}
 fun manifestSchema(reader:Int)=if(reader>=4)2 else 1
 fun requireOwner(actual:String,expected:String){require(actual==expected){"This archive is not eligible for the current Space"}}
 fun mediaEditDescription(owner:String)=when(owner){"primary"->"crop/undo edits";"hidden"->"edited media copies";else->throw IllegalArgumentException("Unsupported Space")}
 fun scheduledStatus()="Needs unlock"
 fun canSchedule(owner:String)=owner=="primary"
 val unsupported="Excluded: clipboard entries marked sensitive, Evidence records/reports (immutable audit chains need a lineage-preserving recovery adapter), web-app sessions and other browser profiles, non-note widget configuration, browser data, credentials, native security/authentication settings, Nova cloud consent, credentials, pending analysis jobs and raw captured message history. Saved Nova advisory metadata and dedup history are opt-in for Nova Space. Owner-entered launcher chat is a separate opt-in for Nova Space; protected conversations, provider bindings and pending requests remain excluded. Saved-app URL queries/fragments are omitted; the built-in Store catalogue is supplied by the app. Gallery sort/retention remain destination choices; an unset favourite is restored only with explicit confirmation."
}
