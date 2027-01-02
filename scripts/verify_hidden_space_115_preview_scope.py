"""Build 115 isolated exact preview scope; never grants release authority.

Historical Code69/Code81 checks remain in verify_sanctuary_browser_scope.py.
For current versions only, this guard carries forward the exact certified Build113
product boundary and admits only explicitly pinned, reviewed development source bytes.
It is stronger than a directory-level allowlist: main and packaged source variants,
manifest/resources, checked-in libraries, and Gradle build inputs are compared.
No network, signing credentials, or production actions are used.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import os
from pathlib import Path, PurePosixPath
import re
import stat
import subprocess

BASELINE = "13d4b78edb06244cdb654b8061a9ac16323f5fd9"
BASELINE_TREE = "29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
BASELINE_SCOPE_SHA256 = "1e470033ebe27015a524b29ae638cb981b9260976e2f8058865e1bc8615970f5"
BUILD113_GRADLE_BLOB = "07f45fa0abc85af039adb862d44fce90addc7aeb"
# Separate Build 115 isolated development scope, not a release-admission script.
# Pins carry the prior reviewed preview and released 114 scope; only reviewed exact bytes may change.
RELEASED_114 = "b1651b17e72cfc71ca10ad2cfed4848ee91de998"
RELEASED_114_TREE = "edc03a40b182d2265e87fd67f1b861004414c3bf"
PREVIEW_REF = "refs/heads/feature/novaos115-updates-about"
CORE_PREFIX = "app/src/main/java/uk/co/traynor/privategallery/core/"
DRAFT_SOURCE_PINS = {
    "companion/CompanionIncomingAnalysis.java": ("e0c8b469d5f6cba7bab006054dd30a6e31c7f28a", "324a41c34c06e2d4cea59672edf5521ba3e00e9a", "674b8b353c907d1d1786d51b7d05a8a2e562bd8a74b90c0b71f2901c63f47c64"),
    "photointelligence/PhotoWholeGalleryStore.kt": (None, "15cb3f38188aad88f01a46f13906c9b27b7681e0", "906216632606029812e57f9eb9bfadcff5f43c616e7b1460b48ee51a1f9ec9ee"),
    "photointelligence/PhotoWholeGalleryPolicy.java": (None, "6e2ccec662bf7807299812dfc80b3efe5b141a8d", "51bda241afc9b7894ac9ac6d143723d8816daddc0b589cba835223fd5794d2ba"),
    "photointelligence/PhotoWholeGalleryJob.kt": (None, "0964bbc1418f3cfea5e396017e00d26d2b8112d3", "73af341006bfdadaf2a8cb8a29c8c52c49976cf2da23bd26a87cebdfd5a6a400"),
    "photointelligence/PhotoWholeGalleryActivity.kt": (None, "8d89611e9100e65a2e31ccde5b953434446e93e0", "e6c0bc6e962286f3705484b1b293190a00fd975075808e997ae78bd4988f0ef0"),
    "photointelligence/PhotoDeviceTemporaryIndex.java": (None, "93010820c9458e2f65f178994ac0fd8441e6b675", "70072618985468a4a14626f7e9b090049e728d2f7ebd102f1081eb521e9748ff"),
    "photointelligence/PhotoDeviceBackgroundActivity.kt": (None, "1073afd2667d9f55e923eeeb2b2fbb349550bcc6", "db54c5a47402611b2b2c2a2b3c30291aa704a1a434bfde521d9c01ca341e9d79"),
    "photointelligence/PhotoDeviceCheckpointCodec.java": (None, "7803a977fe63b2dc384f39b6f0859ed05632750d", "3c344f3334ed1a40082b4ac66b171831fb56deb98dd932f0ec1be51ec10d3dbd"),
    "photointelligence/PhotoDeviceDiskCheckpoint.kt": (None, "20ad26e10fcfad9306bfdf871b2a26860921b461", "93802b2934987a71fadaa57bc39bf035d07f469f0eb93760db96a4f38595d9c7"),
    "update/NovaUpdateTransferJob.kt": (None, "28c33941b23fee6c9f31f0695a380f2d554d0c53", "9a76d88c8a45ef2b0acaf7868ae5176c456bc0f0d276071ddd1359b212912f6a"),
    "update/UpdateJobAdmission.java": (None, "db259296d0239a1a19da5eadc3cdb4fe8409b0ba", "f9219751215cb5ce61a3400ceefe662a3bef1eadf898f8f3daa1a086ce16a0c7"),
    "update/UpdateReadyCandidate.java": (None, "0257304262672df03f01642c623069caae0e03b6", "c3a8403719209c5f1151432ac6fe1e800530476448b0329196a04fec313cbcce"),
    "update/NovaUpdateState.kt": ("131868e85d69c661873b9ef96356ce71210df801", "dc0df29b13c7d76f6ba0aa9fbd439f6a187fedae", "7a13dbe4177d86b91ffee1e6d0e86f4b5e23e76fa2af89ad51d7b6614a4046e5"),
    "photointelligence/PhotoIndexConsent.java": ("8ece6488fa104a06a6bf68b77df9aae801716b35", "68d2fafe408e4ad3265e06dca75482113215ec81", "04ccfa714eef9aa5d307f050b86775fd22c7b6a8edf6589cc82a218097dec5bb"),
    "update/UpdateTransferMeter.kt": ("308af031ec2987cd59f71d60e8e7fb2fe5903613", "aa38d6a7b2ba334cf9b00c906028b2c609d3c361", "09838ef4b70c1daede424d6382231283e7bf9c5e2128a426354e6ccc2e38de69"),
    "update/VerifiedUpdateTransfer.kt": ("20b9f5ca60b28b925e6847c89cc0f880568f06c7", "ecded3277322a166a7560fa2be366f1a46186d99", "3e22a922d89b3eda5fb79e8dd46627f21b20ea58e01e511a6e14ff57730efa37"),
    "update/UpdatePartialFile.java": (None, "c2478d9607c6494c0cb7778f541671a107f6cc0a", "b5801e6b35c07d7ae711654c3450ea9e59f0e993688c2fb9adf61f488990e8d7"),
    "photointelligence/PhotoIndexStore.java": ("ff00cdf393bd6cf32254485bad4c4e9c9c01a9f5", "a788c72142969ca8b24d7bbc94f4274ffa5407b9", "ca9067e89d7a3cc381ad01b0a5c8ec6082d95e94e7f4bef0b5e5e35eb7a2b21c"),
    "photointelligence/PhotoProtectedIndex.kt": ("b57480cd40f54150b3f48c3ac1791666a6daf627", "d01639ec2aceca9def44108679b544dc27efe372", "4903f9ca6bcb60d8a9cd36ce27cb83c1edbc47293f2198789aad59ad75c7524c"),
    "photointelligence/PhotoVaultReviewSession.kt": ("7f133f233ea2673d48b7e3ca57d49b5862d112dd", "d4aa6a4dd2300357c789659c9c2d15ae65c909db", "3a50614ed89d644bec4c93ef1c302bde02b13fdb365950dd8c6a3d83100d7063"),
    "photointelligence/PhotoVaultReviewController.kt": ("c444bf454cdb3921331caeb6bb5b334214cbd205", "e1c25135a5d6d7248103a3eaa647943a51a14f6f", "12fe7d62a8b90c2866e2cba5bfa0fd933cf79716be114c4d7b3c788df41c8d88"),
    "companion/CompanionPendingReceiptPolicy.java": (None, "d4b64dcdb6e71c5bdf5b72c970a9e4f5db02b528", "827227cb2200d9c9164662ac76d3f109b0ebed23ef9b568eb8d550733ede60a4"),
    "backup/BackupPolicy.kt": ("81e5f27fc004489fdd10381f736c7af7b61e508b", "b414d714014038acea42e851e325b75eb79515b1", "fe05669d68fac87b92683c6d7702d44b5b95e0ba444e67ab320811ac28d2baaf"),
    "backup/BackupSchedule.kt": ("b65fda548a435d9e46cf6a83914e25076c5a233a", "6d42dba685efc06cca0a09640392c865618b0496", "787ce4616497a8aa0a91d0d2e4dafce3af85f8fdb4a579719b511e472456110d"),
    "browser/hidden/HiddenBrowserRuntime.kt": ("d6e0242dfc70b62660286c629ce2ce90dcfbe49a", "4ecd2546034a9fe045b21aa8fbe045d860042883", "d7e44c9fc050e32e95f20b1a56a5481bc155809c1a2611fdc28cbcf59b5478b3"),
    "browser/hidden/HiddenVpnBrowserActivity.kt": ("c497be9ec21bcbef7f103a1c3151d13ff0bd8269", "6b933e0b4cf7615cd7836d9f5b63adf1763e6fc4", "268be73aad3a86bc1f5e7b582f014821abe32aa4fb7b100b720f91f0d0a8852a"),
    "camera/VaultCaptureAccess.kt": ("105823d6baf4075edf7ad7dacbb7ef83779bcbaf", "9d9c4326f1cd648bbcfd6fa8b9db92f219bc94aa", "bfb64a091cb103eee0209804d433ed0686c805a1f60c628af2f483cd55b8cc2e"),
    "companion/CompanionChat.kt": ("891717ef5afffe69a8eaabcb239eff094c84a9e5", "412bf6623529c495858a03577b808e7f7b2908c7", "1dcda1a754f9f82c2842d54950775f2235a9af947a5721474ae88ace75e94220"),
    "companion/CompanionChatPanel.kt": ("ea888c2bcb93c4cfea35411aa7113b374e653023", "07b89ebc4193979686418743a37d8aeddf2abd09", "e0679696825d5a70f354cc9af34226c992bdd856b689cf24e9c743a19b946fed"),
    "companion/CompanionCloudConsentPolicy.kt": ("24a5349211d7aa85d74033e47e594b30ef93f695", "46d7756f983eedca83dd384956b877c4ae08f2e9", "c24ed421028ff0e8593464f090cb89af251219847729d65f6f6aaff98f7ae798"),
    "companion/CompanionCloudConsentStore.kt": ("44c7fda67d958bde36d5cdd0ce442d37a8d32e83", "effcf281dae817a45cde4aa477247ac804c386a5", "5456525438bbddf8c5fc65c598739b7c37b08a04e3de38aca94f40f81ec391a8"),
    "companion/CompanionContextBinding.java": (None, "685cf03ebb05f2f29eb38d01c2555d28643ac533", "e4df68c7c0fc08ff17c06d1882cc71cb86d62edfc7fdf5a558b1512bec202e16"),
    "companion/CompanionConsentScope.java": (None, "9fa4dcbe83960f1839726693b4efcf52aac916d9", "ebc8cdd42a5300472144d3331ab5f1934dea8974a9406029a0131dec3a3be6d8"),
    "companion/CompanionDomainIntent.java": (None, "3c3bdfc83025faace83d222e865e814bbddcb9fc", "7877796a9ebcf242aa612ee8b333197add4988e433d6f2c347712aa3de92ba51"),
    "companion/CompanionDomainPayload.java": (None, "ca103a07b96b3e0c38a0c66fe441e7a6788b1ffb", "04fc6dcb51d9ec8efec678635de446178e07025c8285e7d6b974107a4b00ebc7"),
    "companion/CompanionIncomingSignal.kt": ("a4bd0b7b8b21807b3e13a528c065f6b19c108c65", "aa6eec2f492ae2e0790fa7b18546b099b5e6d6f9", "bec2b027329fce356be809b1853940246c7ca907f904c57c53d7931f63435a99"),
    "companion/CompanionIncomingSignalPolicy.java": ("a023e2f50f980dc3235145775f7a193544435027", "fc1346c6840f1607b381a6949078cc2b9cd4325c", "d2d83ff2f7e122ba40e15aa472dc7e57c32e039e5cab845e4123c8aef8516ad7"),
    "companion/CompanionLocalData.kt": ("36c49df44e86e0feb7f05c5de62ecfa751414836", "1fb96f756d903f40dcebff875b35e8d1bffbf4b4", "f9af140c8115159a24b674c8ff8dc15fff93aeaf89149333de0c0b802c9a99a0"),
    "companion/CompanionLocalQuery.kt": ("ea64fb2e48df9831f3868f0c9a39995ecd44408e", "36e70a3df4376bfd2cb82ae6ace2567153d30df3", "1fb36d6256b4e5f5e0962d0a7a0334af77f33d28420883f2726325f699ccf381"),
    "companion/CompanionMessageContextPayload.java": (None, "c7f543fc256fd2e20bb1fe4faf041dee882b50c5", "d6232629f676827a4e34dbfb4066ddace9b175268b7d76e6c9f464aa979e55f5"),
    "companion/CompanionMessageTarget.java": (None, "4e815eafaa91133e19cd596878f6f4921e373a4f", "6bf45b3b784327b48e4a3e777d96a2b61f52c733b5c79bfe40940cd377a1b531"),
    "companion/CompanionOutsideService.kt": ("23932d72365a14b7c0cdd03deee4c40297c84d4c", "a59319e52b82ffa0c4247290af3555c852bfcc1c", "9536dca5f8cc2988e4f58888f0352e50d110501bbfc173a095ebd0e564d4dd42"),
    "companion/CompanionOverlayOrb.kt": ("a5c1fb0fdd7f8504f2f73607b706303d135112e7", "59d83c92ef3c7dfa1c5d88c8d9ae4dc7bc5b91ea", "fe1c95455fbeec6469cd6debef02caddbf548d44282be22cb074c298cb477e1f"),
    "companion/CompanionPopupDetails.java": (None, "163d31426521a461071dd27b4df88529f52ed1eb", "2ecfb6de8120c753d0337f44694cc38e94c8d90d53ad169efb3c0893621724a8"),
    "companion/CompanionPresentation.kt": (None, "4e0721c9c95bc6432d1a87e5ed2adf1259097cd6", "bc9734fedc0a5a16826f778f8dd873dbd44bc505c9e3e93dce75f7ecdfc36be7"),
    "guardian/GuardianCapture.kt": ("fdb1130c2e50473b49de60ca382d7315208f0d3e", "fd437e052cac761d04addca053f0dd9435ed2b51", "fd39b3a18d7eb8002d1bb466eb35e8bee6a48b4ddf424dda8ab9dadc013697e0"),
    "guardian/GuardianLocalClassifier.kt": ("9c8f607517d3ead81c3187aec1bd6f59a9d5d130", "df499befe6b02f2197a9afcfbf2f448f00fd879c", "573f587332c7002b626c8873a8770ae4c05db0a5a4725f3a01c1ece52b986f41"),
    "guardian/GuardianCaptureStore.kt": ("67ed5d123dddfb831a1b94a1d0cf3fa81c65297c", "39af33f9797406fec5d04980ba4a57edfcfdc2af", "c80139e96d8fa1c5cd6ad125b53fb3054b01489704c06418450dac4e2934ae72"),
    "guardian/GuardianNotificationListener.kt": ("061b1e7df61ddd58d9ac1574219ea9790ece746f", "2686ccd92ed38d342397b773364d51ba546cc42b", "12cedf568b5889cf9bc7c78abe94e47930524f6a3a13073ef97974071d57675d"),
    "hidden/HiddenRestoreAccess.kt": ("01c34ea7ed84d4bb65b9904ca478d36d87f1177e", "2e11a63fba0e790df86dc3c01866d6e4015dd219", "83e78768d0b30afb2a669f88ef25b31aaa19b1ed64c1fd87fa26ebbd4a7e19eb"),
    "home/NovaNavigation.java": ("018e08fd28f86ae3528dd5ad634065d6ea595913", "30d70ef7b406e9d2f948e4b8c3570e772cfc01e0", "044609359ad60eab86b4848a20cf1c2ffa5092f24018a2b8df874761063a1b3e"),
    "home2/NativeAppBridge.kt": ("c5a24034382120b5656ad233577a9a570d2ce6ab", "9dcadebfadb54db7b8454389e8f172b9fd09aaae", "bfe4b9508e1080b10ef74300774443baf56221ec998b8b013c963c932c5c60e1"),
    "photointelligence/PhotoDeviceReviewHost.kt": ("d7f60074983936878d54a9653a086273d4420baf", "af1e7b9da3b826732e49cd626ce87a37069d6e04", "31d6bba21827aa9b0681caba87bef2ca6509660c54f42f0f5d37140cf1461ac7"),
    "photointelligence/PhotoIntelligenceReviewDialog.kt": ("fee91937290930fd6495af197b9658150cba550f", "843d4cd65a0e6b0ab42a8137400c7c7968c59520", "e9cbd323210fa2e063e9a3a9dfbefb90e42a717a51c4952f67d6ead9666b3348"),
    "photointelligence/PhotoVaultReviewHost.kt": ("43e58e3320a7a72e88b61ff22b95b88f2a9e1f58", "239cf72397e518b257f8338852c5badb98fc51f8", "cbca707ef4c4dd2175170a05c5c58d666c14ace3ce5ea04715bc2c1ba0e1a052"),
    "ui/NovaBundledComponents.java": (None, "512605e89703c29e5e21c6abdb9d318343a49efe", "9887ccfc601c72b36d15f3d98b1b23eb9c2f5e5c958358e314e973714d3746e5"),
    "update/NovaUpdateDownloadInterface.kt": ("ecc7682132033850d557c179f12ebba656695278", "237c92e9fec8eed4d569237a6d6b565d9748ab50", "63722133b52093bb961226553058e0d851f2374c1c4d6a1767148d921c1013af"),
    "update/NovaUpdateModel.kt": ("f1c61a60fda20099105f9044a376c9882c0c9fd1", "23f2c1d01b165a594246f8509a080280bdb61d95", "eac7b2250479f4ba91994bc94961dc6e96f23ea6523e1aaa163c38a1940ecffc"),
    "update/UpdateArchiveSettings.kt": ("0a2be67ebf96ae10aa9105db6364a0c73fa64ce0", "8149f73cade36c5f708dd9b5c08ca4820ac62fb3", "51868ea3bdfb8adcaa14babc1ea6fa5c44936a5977920172401ee14acda0cee2"),
    "update/UpdateDownloadPolicy.kt": (None, "30dc5170832f7af717515be9edddc8bba69563ce", "6da6d6d336f88b84964d65e5f7bc332408b625bd2cce9352b2e6338064a5128a"),
}

EXACT_SURFACE_PINS = {
    "app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceRequest.kt": ("14570bab710095dbacc803a4d31c9f2c12813ff0", "309f5b83252d6c1abc2aeb0f2994f1cc09e47a37", "0a186ea01b9c7ae05c5a70e10076f2b4c524be1895acba46e7b400680f57965c"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/WhatsUpHistoryReviewWizard.kt": ("90923ac8155f1ca747fe6ca93dc2f63b72ded14a", "2fb1d01ea2d018fcb062d1fe9120e39612704d63", "e370be07bc3071da1b1093e536f9e7df6c8fb2af4b0900ed39e5433fad6ddb8a"),
    "app/src/main/AndroidManifest.xml": ("3686703addaaa4aedb9c29df31614aa6dc3ecf95", "de928631a859f0b0ce61de2672b81230f88f69ff", "986fa5e996645fae985c0530b28307f2eb9a995cb4180d9b9acdbec16197d763"),
    "app/src/main/java/uk/co/traynor/privategallery/MainActivity.kt": ("f3a4eee390804ba1c4d58a3b7c0f3a950203055c", "4fcf60abee59217b80867120325bc78165fd9dd9", "005aa72764dcdd2030337d6c588d961a94767b247f2d4718e3cd81115a80485d"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/BackupUi.kt": ("7b42a3b9f6ecb85ed42d3275f8634d224db40a77", "9ea37b5c50d68948e585178824cd4bee90736263", "12fc381ebc0bfb3f46824ba64a131665be31cbe07e6062a7a16e42c77efb2410"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CalculatorUi.kt": ("419821b9a27d63807ad26911ce637db7ff529da9", "e36e056a187c22e53a2e8be895d5037bf07fb694", "ecc9268cda199d6161b6a1e7dc9a5333e5309c8bf3c6e16da71e6821be61adb8"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionIncomingReminder.kt": ("bf3ce583627550b6f3e55c8e57dfab24439e7d6e", "d4bff71cea3ee1fbba0069d4a9931a0b8b59bd30", "09b8b4bab347dfbd1fa7f031c40c2ec7eced7f21d7eabbd0ab4bbd5837c71a1c"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionIncomingSanctuary.kt": ("482ffda1fc9e2ebeee245df20ad481365c6b264b", "16390098a06b341482ac4db51d708e359dedb875", "b7e6676314799560c07aa83718f60cb8c31f770ab5a9a2d507459a4958801ff0"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionPrimaryDomainCloud.kt": (None, "92ae66982f38fdb50838dcf0541c504eaac179e3", "9f2a99c1c6a379b3913a096c96b5cd672aba29e0154302060cc3b3cbfe7e572b"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionPrimaryQuery.kt": ("00d51c67b2459cc36d2cb453a5c0707ec4fde432", "539e123a4ff2ed9d1c7afb084df9297782ef399a", "f48b0582f919a7f89535412ce2bc50f69a271104a6bfe28cbb89d4127a574051"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionScheduledReminder.kt": ("9d3bf905f520ca284191475fa3cbbe2318fda6e8", "cdfe8b9d02cd95d49a0a4217c051e9fa4f963233", "1a35bcd7e4058e0fee5b7b6f71dab1a63efee67321e3ed20881a904c705677a3"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionTransferredReminder.kt": ("708189e65d887f72e7a62185a22717dfc2f4db74", "d712a468ba394f8056755ba4449477d30ae6c2ec", "2b36db24b92d802dd06e75bb6c6c1cbf92400acd72e78683117dbfcb56286d45"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/HiddenSpaceDashboard.kt": ("7c6f7c3a34ad2e350aa4fe332d291a3c41309504", "c41147468674e9608bbb4c1bb19eeb09dc299682", "97718e0653305dd19dba9c43d687636f1109e7b39a04f071a3c8a384bd48d559"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/MindUi.kt": ("75d38c7c66338e9da559511657e1efa014618edd", "8f1512095e21842085edacbda1e2b58d6171f545", "f835daf95558dec8ff045996857c70b94faa97df0cf524bffd1ab1e6a8898898"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/NativeBrowserFacade.kt": ("a7bc2f0e1280615a0394d9cbdcf4cdf8147e35fd", "200096ecb920ef6a0d482cce91a333e8039faeeb", "623206934bb568607c00071e8aa48d392cacafa35644e0e6466a56500ded4b68"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/NovaFilesScreen.kt": ("3b7583452e0ce2e7bf7a7dba6724a08482f6972c", "593f2514f755fb8bfa40e22e2d0426a8bba212e6", "54ea3701586c4170f18e4d3d674c6e2abda65c21ade8ff436dbae203e368d48a"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/NovaFirstPartyStore.kt": ("b7cb5206742fc82155791b561ba12dba2a45059b", "b9e9075911995748dbac585481a8006e3e1c62d3", "6d17fb56278d2feb8591d427a2a665b52ff2fdcefd7767a820291cb20f8c4191"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/NovaNotesDraft.kt": ("ef5a9c2924daa71b45d3f6ba0e0362d10e88d466", "afb6072c193e43b7e7fa10ccb1407842cad3eb35", "956cb320b995b6e51c1c819db047be07751b1ee57c8b89553fe3a856986cb32b"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/NovaTasksScreen.kt": ("ae269dd4d2fa9a14112922272bd017ba9e7983e1", "b58932d028b8528b6cb4565e987102cac24a05c1", "98c2160702db22c4215f953156c77fabdf72343676d0fec7fa23e149343746b7"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/PreviewData.kt": ("c43ac7e6d561e02b3005f6e19b61ff7705f8af4f", "9855789e37527480dd54bc1f505c023e33e8d3a1", "0783e63190f93ba41d68ebec800a9d2a51328f49ac6388893b8a407769ebd999"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/PreviewUi.kt": ("a89b7b65bf3e2728cdd4cfca14995bce571038a8", "bc552331f83f15542fbda3e3f71533e7fc37b9dc", "968eacd1d06bf5b915e8be9403f8be512c4d619c5668609d40f2703ce17aea92"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/PrimaryWorkspaceLayout.kt": ("4e3b557ff5c214b3719ce30e2a2b5fe3644038c8", "3609cdf148613129b5abea66a022da148db80b0e", "41acae1d03bb0efc97298d32524b388a1b4723bf54740789d75100f43e119fe1"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/PrivateWorkspaceDashboard.kt": ("1bf90d85c8a655333048cda414a114fa81c7fefc", "9b02c9b23002438dcbc13cc91b301be16fccd825", "6e48ea633c97d5ade3d3f2bac8e561fe03feb93b49f5e8ee4793e1af72c7fec8"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/SanctuaryChallenges.kt": ("1900189130626b2e7638d55807cd2c4b73fd2593", "23bec1406742bf40c3504ad832bcd7bf2615b22b", "b8abb5b5cb7dac76097789fcb62582371dad62cad21893bcd183af1dc9874773"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/SanctuaryHome.kt": ("a42e86203f9bdbd4b9e0d6c36bb2e04d82ea0ace", "bc1d81ca3d844ebe9ae7ac73af3a5f01baa3053c", "2ea674b8534fad2fa46f4677877d3e8fd42fb7695b5a07656c7d27dac45c00a9"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/StoreUi.kt": ("fc0f19826b30ddaa0fca3d8ce0d9f9df99c0d5f2", "9ddd7307de3ba41bfc935690982756dbda8b2207", "2e0e9efcfc155d40a9aeaaef4517d4d39a67737093f985b9391f3278e50be182"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/TaskAssistantDenialDialog.kt": ("5e25d4ebebda888a8efd23d352887108485a6f98", "77147069e755d916b6fc791ec7bbb58fa56a56eb", "1689959eb27c89efa4241c9ec4f2c19b002a82ba1d72473201534128dd3ac08c"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/WallpaperEditorHost.kt": ("cb78b6c6acfe04a7d0f3ec45cc3013bfa9e25175", "f0e8251e3724e5c9ed9585e2debbe58c78cc3ef6", "26426674b52f1975badc47b826a8c67d1d3754ab96079b7c11b845d8517c44f1"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/WorkspaceAppLibrary.kt": ("9b8d6811431aec716fb35cce3213232d09d9a957", "663fec3433d5db5e2d363fbef6a1281a8aa4432b", "d1dda90829945d2363436dd59314e8db28ac2a16baebabd5cd24018d1e06ac7e"),
    "app/src/main/java/uk/co/traynor/privategallery/intelligence/ConversationMemory.kt": ("7a02830301d9deeb9f8c0da5ece6ae6813db0245", "71766229bf8c0fcc50ca9bc9722b22f715252e1d", "743aa540f220b1eed5f5a6f499c77e7e1b178bce08b37bde4229e90d3a36a8be"),
    "app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceScreen.kt": ("9376e5e127011240625ce13530331a9696969bda", "dabc8cb52eb752d245f3a9b474d19637bf611c5a", "d979a929cfa0c21ce319135280d00a298f473ee84e8e227741e661caa5803139"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/CloudTeacherSettings.kt": ("5950267211b1686bace59d0a4298577776068574", "5e833636670aa75b5a23bbc03237ee34548c38c8", "8938df05217088cd16bbbd36fd0417e933dd3c4e256d6afb77427d470893f647"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview.kt": ("65d22126531c413910ee2897c515b407d89e2321", "e088c863c51fd22f75c2cb8eb8f75a9d7b22782c", "d6fb04085a3effa1d14230ea92e9a85d7d339c8e5ed222a08ca2553fa6a52ed1"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/GuardianMessageCopyActions.kt": ("a2adf01efb650dfe18088194e97d264e4dc06bd0", "22f12425772de1d0a651eaea7c44c77876d77ef0", "03d898f316f2887d22035910a781d445c45506ae4b4083b4ff4a0f5bc903c4d2"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/GuardianSafeNotifications.kt": ("9f11a698ca030843fd087349fb30adb1b79cad19", "d957f3df3053aaa04f1f01d2a4359ad77c90da89", "8811619750607592b61bfbc06f3b0a592146617129e5191823d395aca38eb78c"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherBuiltIn.kt": ("66581d364ecf8c93c10c47a9a0cd1b8134a67775", "0357fda15a5553a40a2fefb488f1d5eddc685ffb", "635056a9b593d678d0d5d743dc7989056f9ea6bb076a43107ee2ec08eace1911"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherExitProtection.kt": ("df3fec162aa6d720ff8cbdcd95519667c2028d73", "71d342c1417e7567c386006d51e3433f74d2ff8b", "27be1ecb14942c59e9fdd20143ce5aa814ce80ded3589b9d36767ba6a3db95a6"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherExitProtectionUi.kt": ("4fe2b5c90d9da361011c1e630be6fd635afadf1c", "f5cebb640e03b2a1167501eeed5144cf5e9e19a9", "784f4d800a01b5310c60dcc5acb5eea5e06952a0c17bd83e63eb979d9b43dcc7"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherPremiumMusic.kt": (None, "4a52dc4228ffffa9e4e981e6f390de8b8421c382", "479cbf4bcd35e5408d38bde9f117660337e011bc6d24221b48b2f6e4b327a9b7"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherSettings.kt": ("0fd690cbaeee3a34a3e6243e37cf836c9885743c", "77789d0052e680c05f89f5fddb6bb8b9f1f48243", "5d67de3b70281b4138e71b7c745a4b906cb67dfa2eb3ba531dde8df89a27c83b"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherStatusMode.kt": ("1ae005746106fd42b3e07cdfa03cb8d90c5e0cc8", "902dba4d5d4a09beb782a32c6eb76914e1e79d31", "c399daa45bf33a9a64690c296d90df6fca5850d0e9e631ecef6593d1cb12a4fe"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherThemeClock.kt": ("abd3339a723d4754eb2bfd1b27931e17fda36f6f", "ffd878b96808e7b4416f0bfef2ee0d0b373a8372", "ed9b1e94224e68b357268eaea20da853c3ece32656ccedf4f4228b5758551f35"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherVisualEditGrid.kt": ("ff96132efb7b56fb994940d996b7b22a7ce9e9f1", "1856ee5ae91b17a0d86a81b7612669f4f546d01f", "abf9db960beb15d4b4d2664dfea0a3d7d9246d4e4791fb171f0a1ac8d5b3e09d"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/NovaCompanion.kt": ("01065821df6c706bb97984608be3ab2262576e34", "84670d0d675755f86beb007f67cbda8a2111dc1b", "2f5dd89179d61d2ddc715b92fa8aaaa555ce3fc647fb5cf1fb0e3f1e0caf41d9"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/NovaLauncherActivity.kt": ("5c68afc8d2d42ce90d15fb9a96c7f42a47f24ade", "2db10d4749dfdade59109b52b23cde5b1ed1091a", "6382df38a3b512c4ebb490acb493395e775fd62f2e6baa882f83244182926bc0"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/NovaLauncherScreen.kt": ("57129d0d6dd7d65a99c64e07edb0f12a1bbcced3", "33e1806c56d07eae85a7b93bdb4a50c717a1c4e1", "83dd638cd1a78670e186ae678d2fa2a1e3d77e049b9b03fb42268613aa5fac70"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/SettingsDashboardShortcut.kt": (None, "300f028fd88dbb4378660e2eff86847944dfee87", "a76769e82769c5830ce55625736242c3fe84c3dd25e4e6a78be935b000b227d7"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/WhatsUpScreen.kt": ("79acf9c8e5a7cf6da0e30ea119ff58478be1c48c", "37ed102bf1c0532feec3dab0abd34d49d5c5bf24", "189197bf1a0c3af9378ba79d804426e819cc62592927900882c456c89b059443"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/WorkspaceLayoutOptions.kt": ("52318edfc916a9f01b22dc8abbc69c1ccf4cd7b0", "14813801b7d4eb57cc542d1753ef524ad052d7da", "54017c2cb11986baddfa5777d421d14205a474c6f7916d098cb58a79733bf0ef"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/ControlCentreLayout.kt": ("4ebd811d742839c52000fa273581f3d66321e736", "a61521192cd73c3a38144e4a30f77cf23d3ab0a9", "150b76c029d68ee4b49983fa9f8c502f50b1ba43b5e6aae5e89a7a1ad8bde7d1"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/ControlCentrePlatform.kt": ("665452558496aaac4d43f8ec2daaab3a661a00b2", "98341a965d9be7c7c51b0af068e0202991d5d418", "bdcf3c7151c64a179a1b33e81809c75e967cd68b2cc7e586e24b526e6fc6c189"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/HealthConnectSteps.kt": ("b85922be5a86c27da0c237934457362485e9a6ba", "5f13f00608342be5dfffd0d80a77707700782fb2", "0f57801f67d1d38f94c9212fb776f9d9e1dfe25f8c5f26945de2cd1e7951ebd1"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/HealthMindScreen.kt": ("88b1ce0ca322828e8b4f716035a4e84e775b75e8", "58561c6ebc5e1cd553e690c6e16ca73e61cc69dc", "a268b3c982705f33093b38f81226f0322b018e1dd2fa2c94c7de1f94035c616e"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/NovaControlCentre.kt": ("1a18c05cf56d45fdd509a55178a8442f5e3f2351", "f7c0e542820b37fdbb8e0f29f1ee0f1987dcd143", "81b9196271969ff3958a1a4c939517c6d3f1d6a3c64c8f899084efcfffba207c"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/NovaDiscover.kt": ("4b946c9becfd2e07e5e4b23ad76aa44204d305d3", "f9616f1918595d292bda58a01ba4a9aa06e233ff", "2cebe8c15b7af60677c2d92b7cb4e8f164ef9c7fbc37271c1c90650d5aad9fac"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/NovaNotificationCentre.kt": ("d2099b2d36f39164f2009231974056b8bdc30ae8", "7463b45d1ab1927e875105d5fa91a19e69ceee24", "37957657d586d81ce9588bc1e1a68cb8dfd479ca51cfc51327a696cd958e9783"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/NovaShareHub.kt": ("03a3675fa0cf189ebd21d41e0e01f4090c75a625", "f18c5131a9fc185b8cf519b75fa4ddb7cb030dee", "1e43eb642f437208cb186322b4e20825c6e542d8b139fbe881d91babf3991d84"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/NovaUtilities.kt": ("288c793da5e5094e307e72de6c10aabdef0d1e8a", "4cb28c45858a236ecbf24d1ca3a294913ced29e3", "7ce636b376698e2882130b78513031ada49e6091f9d8bfe1ac5781f819c673e8"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/NovaUtilityContacts.kt": ("dbbc74737146f7e0f6e4e494b83441785d3ffbd5", "ea567f18d83c0fd2b77d0544d775cff1480765bd", "d0b3839ff424d3115e17d0bfcb95e5af0a3c3f599f943dd70fd91c9aab7eed6d"),
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/OwnerAcceptance.kt": ("659697d54037c315b47c6f481d68ef2767057c90", "704acefdc2dd501186f875f3307e8f91b6c112ba", "248421b6c75611185689afb3fd37b34a127ea5f38c927f5e27322b084ccdebd6"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/BrowserV2Home.kt": ("6b58a50c36edb230e713b089b796753a2de7c124", "f224d2d8970c516ea0aacc9963b2f6da421cd139", "c8611008d6e51167cc750a293a84b06f7bdd331f07d6350023eab863900ec64d"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/CreateImageSheet.kt": ("ec3640d2df0227ef55fe494644775bd8523b1875", "2bd991cce1915a00e7558a7d175df513ce635122", "d6e185b972ab9dc1fafd3351b74de4fcba03824dc36f4b64f424731ed1a8d7e1"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/EvidenceAiDialog.kt": ("6fa34344e2e47c922ed10f8023ff8fffcd50eb50", "e874580b836a4c0ef63667bd678cf112fb566cda", "f452dacd09aee2b3950c0ad03b214670459e33640d5f65caf294f29141757c16"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/EvidenceImportReview.kt": ("5ad65ccc876d0eed0b632f48db71aac5eb250226", "65440a8342fdb548356d9343955183b37a37b16e", "6c12774de9835cf063a5379ae38d5d8bf283e79eb7751d22bb10e151a8b53728"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/EvidenceLocker.kt": ("6ec99dc57541052790ed807a1ce524db48089e25", "51708bfed76a99a6b6dfc1fba9d795a5faed3b58", "26836ef37363d34ff4b0ab8bfee5f3a457eedc9a24e9b799a7bccbac0dd9d991"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/EvidenceOverview68.kt": ("7be25e1f0e752799064781fcfa8ae814d99a7efe", "3cc8d35068c572a3b68297034b77ea6227f9b5b7", "c7af9d73d1e3f02513a4d6c5f0e460916ae8a0bc808ffbad36dbce158b3c0b71"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/FullscreenMediaViewer.kt": ("f6f05d50415302907a316a6131518abff2103989", "9f13a43b26026f770ff9b7d2253e7ef03f47fc30", "77a6cd6a06572ae5d3869794869345afd922c67da1fcf58b9043079c36a7c5a9"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/HiddenBrowserHome.kt": ("293d22d31ff4c0d9d3d344470489fec35f3258ad", "bb8a952d343bf1965a7049c1e94a1f5f21ef90f4", "a7c3f7347555cc29216d716d59ee04cbd4aac37cf39a68cfbced94e0d4fa8930"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/HiddenFoundationDialog.kt": ("0d0034b8336bbd88e2c8320ca2354e5ef4730791", "a51e0a54464834c54162ada5066043b9eee7cc33", "6d25b052e262f7fba772d61dd9b659db6c2ae443ce2e72e8bc137fcda756c58a"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/HiddenRestoreDialog.kt": ("60471ca8242f24d0096ce44d3f9c67a483e842e2", "bd7f541693e9566ccc50e5fbcdd1dc354fe9eae9", "d2a18729a5e32b142df61b23044b2e6b87603f58ae8af7b6e8ba1cb35c1669bf"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/HiddenVaultDialog.kt": ("792302fbe494b1cec044a6b5d18cbf0345f7184f", "b26addc595bfca73192cf6d4b01974d9b4aff57c", "28ff7dbb1efabe15cd7ddef91c1032fe73e953b8c5ba6d636d94ff0da406fcf3"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/NovaPremiumSettingsHub.kt": (None, "b2fc0f3172b1e3372be4d788d5f2bb313f5e2a64", "2bafdb49efeae05b9712c535d9fcafdae5bd74395aa0429af1c7b1fad9066b1c"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/NovaUpdatesAboutHub.kt": (None, "0bd591ef90cca6aff179bc9d989086f6615861ac", "1df0c40605d4d2b6529348109050214dc8b04e7b3adf4e70b4e6daf193f46ee8"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/PrimaryCopyDialog.kt": ("1d676fc66d15bff0b1d125e0b788dfabba8b886a", "9facf211986b57869710e1a6cccb83816f0f3b5c", "3b996ab4b4de1de54359d9b0b5e4497b44532cf6d6bc530d9704c525d0067027"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/PrivateAppControls.kt": ("cea5fc20caaa571cefe92465f16029516500a321", "b82d5e8f68b1bde708c054a5d880f5e4752d2f1f", "c35f2d4f1b66cd019284edf985d3c624642def3108528e2c27488627150eaa88"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/PrivateAppsLibrary.kt": ("5ee709b81de4bceeacab74e9bcfad6ebe197268b", "84bcf6c59ba9870ee34af305f4e1de952171044e", "5dc0e7aa341e2963050f37f7795b7fdc7a678d3ef72bce1e0c8c102e28d600c5"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/PrivateHome.kt": ("435ed2cd41c2975746fd4e12bd3344e9ea1671f9", "cbf132f540132e0a10e77586e7178ab405beaa68", "490f87ade15cf9a1f6324a8cdcd24905c3a669cf4c55088755d3e117de8afd78"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/SyntheticHiddenGalleryDialog.kt": ("c30c49b3dcd72899ae142ee8b316d2e5f1e67f81", "20acf8a2f2ce4990518775d86b3b52727c7e5788", "7a62f3a1673f353372cccb5822467c1fa6d1fd75204ada4e02191c87aaed1ab5"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/TransferHistoryDialog.kt": ("ab98e7010fe7832cbde5f69bc35ba92a1f949626", "f6e9af31ecd3a75bba8e06f0440889947b56ee16", "4c1917fca3ba41962da43f8d57119d9e8ad64244a2767d5cc73c36ed72d828d5"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/VaultStoragePanel.kt": ("27a189739fce899e86c44c0269ce3b7ed7279c05", "48c5d5d5c64c686306bb30ee3934164f212b87d5", "34d107c37a07096fddcec8e425f730c7178ed907979bd4fb5063c6f4dea1acab"),
    "app/src/main/res/raw/discover_roadmap.json": ("ca3e3cf488f3902306d824661efa5c3a54502a77", "29d4877bf5c881992be1f40169346ece61874356", "36df1226630a2a26df15e21296caadd20947a716113191413ee3b57bef793f6c"),
}

HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")
SOURCE_DIR = "app/src/main"
GRADLE = "app/build.gradle.kts"
GUARDED_DIRS = (
    SOURCE_DIR, "app/src/debug", "app/src/release", "app/src/nativeMessaging",
    "app/src/rehearsalEdition", "app/libs", "gradle",
)
GUARDED_FILES = (GRADLE, "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
                 "gradlew", "gradlew.bat")
GUARDED = (*GUARDED_DIRS, *GUARDED_FILES)
MODE = "100644"


@dataclass(frozen=True)
class Entry:
    mode: str
    blob: str


class ScopeError(ValueError):
    pass


def require(test: bool, message: str) -> None:
    if not test:
        raise ScopeError(message)


def git(repo: Path, *args: str) -> bytes:
    return subprocess.check_output(["git", "-C", str(repo), *args])


def git_blob(data: bytes) -> str:
    return hashlib.sha1(b"blob " + str(len(data)).encode("ascii") + b"\0" + data).hexdigest()


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def guarded(path: str) -> bool:
    return path in GUARDED_FILES or any(path.startswith(root + "/") for root in GUARDED_DIRS)


def safe_path(path: str) -> bool:
    return (bool(path) and not PurePosixPath(path).is_absolute() and
            ".." not in PurePosixPath(path).parts and
            str(PurePosixPath(path)) == path and guarded(path))


def inventory(raw: bytes) -> dict[str, Entry]:
    require(raw.endswith(b"\0"), "Missing or unterminated exact source inventory")
    entries = {}
    for record in raw[:-1].split(b"\0"):
        info, path = record.split(b"\t", 1)
        mode, kind, blob = info.decode("ascii").split()
        name = path.decode("utf-8")
        require(safe_path(name) and name not in entries, "Invalid or duplicate guarded path")
        require(kind == "blob" and mode in {"100644", "100755"} and bool(HEX40.fullmatch(blob)),
                f"Unexpected special file or invalid blob: {name}")
        entries[name] = Entry(mode, blob)
    require(set(GUARDED_FILES).issubset(entries) and SOURCE_DIR + "/AndroidManifest.xml" in entries,
            "Build configuration or manifest missing")
    require(all(any(path.startswith(root + "/") for path in entries) for root in GUARDED_DIRS),
            "Guarded source variant or build input directory missing")
    return entries


def version_bytes(baseline: bytes) -> bytes:
    code = b"val novaosVersionCode = 113\n"
    name = b'val novaosVersionName = "2.6.10"\n'
    require(baseline.count(code) == baseline.count(name) == 1,
            "Certified Build113 version declarations differ")
    return baseline.replace(code, b"val novaosVersionCode = 114\n", 1).replace(
        name, b'val novaosVersionName = "2.6.11"\n', 1)


def classify_version(baseline: bytes, actual: bytes, draft: bool) -> str:
    updated = version_bytes(baseline)
    if draft:
        require(actual == baseline, "Explicit draft mode requires unchanged Build113 Gradle bytes")
        return "114-draft-local-only"
    if actual == baseline:
        return "113"
    if actual == updated:
        return "114"
    raise ScopeError("Unsupported version or unexpected build configuration; exact review required")


def pinned_changes() -> dict[str, tuple[str | None, str, str]]:
    return {**{CORE_PREFIX + name: value for name, value in DRAFT_SOURCE_PINS.items()}, **EXACT_SURFACE_PINS}


def expected_inventory(baseline: dict[str, Entry], baseline_gradle: bytes,
                       version: str, pins: dict[str, tuple[str | None, str, str]]) -> dict[str, Entry]:
    require(version in {"113", "114", "114-draft-local-only"}, "Unsupported scope context")
    require(baseline.get(GRADLE) == Entry(MODE, git_blob(baseline_gradle)),
            "Certified build configuration does not match baseline tree")
    expected = baseline.copy()
    if version == "113":
        return expected
    for path, (old, new, new_sha256) in pins.items():
        require(safe_path(path) and (path.startswith(CORE_PREFIX) or path in EXACT_SURFACE_PINS) and
                path != GRADLE and bool(HEX40.fullmatch(new)) and bool(HEX64.fullmatch(new_sha256)),
                "Invalid exact Build114 source pin")
        require((old is None and path not in baseline) or
                (old is not None and bool(HEX40.fullmatch(old)) and baseline.get(path) == Entry(MODE, old)),
                f"Build114 before-pin differs from certified source: {path}")
        require(old != new, f"Unexpected unchanged Build114 pin: {path}")
        expected[path] = Entry(MODE, new)
    if version == "114":
        expected[GRADLE] = Entry(MODE, git_blob(version_bytes(baseline_gradle)))
    return expected


def compare_inventory(expected: dict[str, Entry], actual: dict[str, Entry], context: str) -> None:
    changed = sorted(p for p in expected.keys() | actual.keys() if expected.get(p) != actual.get(p))
    require(not changed, f"{context}: unexpected guarded paths (missing, extra or altered): {changed}")


def check_directory(path: Path) -> None:
    require(stat.S_ISDIR(path.lstat().st_mode), f"Guarded directory replaced: {path}")


def checked_bytes(path: Path) -> tuple[bytes, str]:
    require(stat.S_ISREG(path.lstat().st_mode), f"Guarded non-regular file: {path}")
    fd = os.open(path, os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0))
    with os.fdopen(fd, "rb") as stream:
        mode = os.fstat(stream.fileno()).st_mode
        require(stat.S_ISREG(mode), f"Guarded non-regular file: {path}")
        return stream.read(), "100755" if mode & stat.S_IXUSR else MODE


def worktree_inventory(repo: Path, pins: dict[str, tuple[str | None, str, str]]) -> dict[str, Entry]:
    # Do not use git diff alone: ignored/untracked files or a replaced symlink
    # in the compiled source tree must not escape the exact-source check.
    for directory in ("app", "app/src", *GUARDED_DIRS):
        check_directory(repo / directory)
    result = {}

    def add(path: Path) -> None:
        relative = path.relative_to(repo).as_posix()
        require(safe_path(relative) and relative not in result, "Unexpected guarded working-tree path")
        data, mode = checked_bytes(path)
        if relative in pins:
            require(sha256(data) == pins[relative][2], f"Build114 SHA-256 pin differs: {relative}")
        result[relative] = Entry(mode, git_blob(data))

    for path in GUARDED_FILES:
        add(repo / path)
    def walk_error(exc: OSError) -> None:
        raise ScopeError(f"Unreadable guarded source: {exc.filename}") from exc

    for root in GUARDED_DIRS:
        for directory, dirs, files in os.walk(repo / root, followlinks=False, onerror=walk_error):
            base = Path(directory)
            for name in dirs:
                check_directory(base / name)
            for name in files:
                add(base / name)
    return result


def verify(repo: Path, draft: bool = False) -> tuple[str, int]:
    repo = repo.resolve()
    require(Path(git(repo, "rev-parse", "--show-toplevel").decode().strip()) == repo,
            "Run in the exact repository worktree")
    require(git(repo, "rev-parse", f"{BASELINE}^{{tree}}").decode().strip() == BASELINE_TREE,
            "Certified Build113 tree identity differs")
    try:
        git(repo, "merge-base", "--is-ancestor", BASELINE, "HEAD")
    except subprocess.CalledProcessError as exc:
        raise ScopeError("Candidate does not descend from frozen Build113") from exc
    baseline = inventory(git(repo, "ls-tree", "-r", "-z", "--full-tree", BASELINE, "--", *GUARDED))
    observed = inventory(git(repo, "ls-tree", "-r", "-z", "--full-tree", "HEAD", "--", *GUARDED))
    baseline_gradle = git(repo, "show", f"{BASELINE}:{GRADLE}")
    require(git_blob(baseline_gradle) == BUILD113_GRADLE_BLOB,
            "Certified Build113 Gradle blob differs")
    actual_gradle = git(repo, "show", f"HEAD:{GRADLE}")
    version = classify_version(baseline_gradle, actual_gradle, draft)
    pins = pinned_changes()
    expected = expected_inventory(baseline, baseline_gradle, version, pins)
    compare_inventory(expected, observed, "Committed source scope failed")
    # Reject staged and worktree modifications separately (even if one
    # accidentally restores the expected bytes in the other).
    require(not git(repo, "diff", "--cached", "--name-only", "-z", "HEAD", "--", *GUARDED),
            "Staged changes in guarded source")
    compare_inventory(expected, worktree_inventory(repo, pins if version != "113" else {}),
                      "Working-tree source scope failed")
    return version, len(expected)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--draft", action="store_true",
                        help="Local-only Build114 draft verification before the version bump (never use in main CI)")
    args = parser.parse_args()
    if args.draft:
        require(os.environ.get("GITHUB_ACTIONS") != "true", "Draft mode is forbidden in GitHub Actions")
    require(not args.draft, "Draft mode is forbidden for the Build115 isolated preview")
    repo = Path(__file__).resolve().parents[1]
    require(git(repo, "rev-parse", f"{RELEASED_114}^{{tree}}").decode().strip() == RELEASED_114_TREE,
            "Released Build114 tree identity differs")
    try:
        git(repo, "merge-base", "--is-ancestor", RELEASED_114, "HEAD")
    except subprocess.CalledProcessError as exc:
        raise ScopeError("Preview does not descend from released Build114") from exc
    if os.environ.get("GITHUB_ACTIONS") == "true":
        require(os.environ.get("GITHUB_REF") == PREVIEW_REF, "Preview workflow ref differs")
        require(git(repo, "rev-parse", "HEAD").decode().strip() == os.environ.get("GITHUB_SHA"),
                "Preview workflow source differs")
    version, paths = verify(repo, False)
    # Preview metadata remains 114 solely for existing instrumented fixtures.
    require(version == "114", "Build115 preview requires exact 114 fixture version metadata")
    print(f"PASS: exact Build115 isolated preview scope; {paths} guarded files; "
          f"released baseline {RELEASED_114}; frozen baseline {BASELINE}; scope {BASELINE_SCOPE_SHA256}; "
          "NO product certification or release authority")


if __name__ == "__main__":
    main()
