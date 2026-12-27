package uk.co.traynor.privategallery.core.vpn

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val IPVANISH_ACCOUNT_URL="https://my.ipvanish.com/"

/** Use a bounded buffer and strict UTF-8. The downloaded private config is never copied to a NovaOS plaintext file. */
internal fun readBoundedVpnConfiguration(input:InputStream):String{
    val bytes=ByteArray(32769)
    try{
        var total=0
        while(total<bytes.size){
            val n=input.read(bytes,total,bytes.size-total)
            if(n<0)break
            if(n==0){val value=input.read();if(value<0)break;bytes[total++]=value.toByte()}else total+=n
        }
        require(total in 1..32768){"Profile is empty or too large"}
        return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes,0,total)).toString()
    }finally{bytes.fill(0)}
}

/** The system browser owns TLS, sign-in, downloads and any Android VPN lockdown.
 * There is no direct-network path in Nova Browser and no credential collection. */
@Composable
internal fun IPVanishSetupCard(openOfficialAccount:()->Boolean,onImport:()->Unit){
    var confirm by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text("Set up IPVanish",style=MaterialTheme.typography.titleMedium)
            Text("Open the official account in your browser, select WireGuard, generate a configuration, then import the downloaded file. No existing NovaOS VPN tunnel is required. Android VPN lockdown still applies.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={confirm=true},modifier=Modifier.fillMaxWidth().testTag("ipvanish-official-setup")){Text("Open official account")}
            Button(onClick=onImport,modifier=Modifier.fillMaxWidth().testTag("wireguard-import-download")){Text("Import downloaded WireGuard profile")}
            Text("Your previous profile is retained if validation or encrypted saving fails. Keep downloaded private keys secure; remove the original download yourself after a successful import.",style=MaterialTheme.typography.bodySmall)
            if(error)Text("Unable to open account. Existing VPN settings are unchanged.",color=MaterialTheme.colorScheme.error)
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Open IPVanish?")},text={Text("This opens https://my.ipvanish.com/ in your selected external browser. Its normal protections remain in place; NovaOS cannot override Android's VPN lockdown. Return to this authenticated settings page to import the file.")},
        confirmButton={TextButton(onClick={confirm=false;error=!openOfficialAccount()}){Text("Continue")}},
        dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
}
