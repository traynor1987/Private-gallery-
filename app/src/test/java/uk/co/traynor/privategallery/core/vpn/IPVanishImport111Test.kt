package uk.co.traynor.privategallery.core.vpn

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class IPVanishImport111Test {
    private val packageName="uk.co.traynor.privategallery"
    private val valid="""
        [Interface]
        PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
        Address = 10.100.0.2/32
        DNS = 10.100.0.1
        [Peer]
        PublicKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
        AllowedIPs = 0.0.0.0/0
        Endpoint = 192.0.2.5:51820
    """.trimIndent()
    @Test fun invalidOrRevokedImportRetainsWorkingSelectionAndNoDuplicateProfile(){
        val root=Files.createTempDirectory("vpn111").toFile();val key=ByteArray(32){7}
        try{
            val repo=VpnProfileRepository(root,key)
            val first=repo.importAndSelectValidated("First",valid,packageName) as VpnProfileImportResult.Accepted
            assertTrue(repo.importAndSelectValidated("Split",valid.replace("0.0.0.0/0","10.0.0.0/8"),packageName) is VpnProfileImportResult.Rejected)
            assertTrue(repo.importAndSelectValidated("Expired",valid,packageName){false} is VpnProfileImportResult.Rejected)
            assertEquals(first.profile.id,VpnProfileRepository(root,key).snapshot().activeProfileId)
            assertEquals(first.profile.id,(repo.importAndSelectValidated("Same",valid,packageName) as VpnProfileImportResult.Accepted).profile.id)
            assertEquals(1,repo.summaries().size)
            val next=repo.importAndSelectValidated("Next",valid.replace("192.0.2.5","192.0.2.6"),packageName) as VpnProfileImportResult.Accepted
            val reloaded=VpnProfileRepository(root,key).snapshot()
            assertEquals(next.profile.id,reloaded.activeProfileId)
            assertTrue(reloaded.profiles.any{it.id==first.profile.id})
            assertFalse(root.resolve("vpn-profiles.enc").readBytes().toString(Charsets.ISO_8859_1).contains("PrivateKey"))
        }finally{key.fill(0);root.deleteRecursively()}
    }
    @Test fun downloadIsBoundedAndStrictlyDecoded(){
        assertEquals(valid,readBoundedVpnConfiguration(ByteArrayInputStream(valid.toByteArray())))
        assertTrue(runCatching{readBoundedVpnConfiguration(ByteArrayInputStream(ByteArray(32769){65}))}.isFailure)
        assertTrue(runCatching{readBoundedVpnConfiguration(ByteArrayInputStream(byteArrayOf(0xc3.toByte(),0x28)))}.isFailure)
        assertEquals("https://my.ipvanish.com/",IPVANISH_ACCOUNT_URL)
    }
}
