# NovaOS 2.5.0 Build 106 Test Edition

Test Edition restores encrypted NovaOS archives into its own app storage.
Its app label is **NovaOS Test Edition** and its Android package is
`uk.co.traynor.privategallery.testedition`. The Production Edition remains
`uk.co.traynor.privategallery` and uses the existing production updater and
release approval. Test Edition uses its own signing key and has no access
to the production app's saved state.

## Install alongside production

1. Open the signed Test Edition APK from the Build 106 Test Edition
   workflow artifact or the owner delivery. Check its SHA-256 against the
   included `SHA256SUMS`. Android should identify it as **NovaOS Test
   Edition**.
2. Install the APK on an Android 17 device. Leave the existing NovaOS app
   installed and leave your current Android Home app selected.
3. Open **NovaOS Test Edition** and select **Open Test Workspace**. Create a
   Test Edition PIN. A separate PIN keeps test and everyday access distinct.
   On **Recovery key**, choose **Copy Recovery Key** then **Paste Recovery Key**,
   or choose **Save Recovery Key File** then **Import Recovery Key File**.
   Keep the plaintext file somewhere secure. Android may lock NovaOS while the
   file picker is open. Use the Test Edition PIN if prompted when you return.
   Acknowledge that you stored the key securely and select **Continue**.

## Back up production and rehearse restoration

1. In your everyday NovaOS app, unlock the space you want to back up. Open
   **Nova Backup**, choose **Create backup**, select a document destination,
   and save the archive recovery key separately. Confirm **I saved the
   recovery key**, choose **Encrypt and verify destination**, and wait for
   the verified backup receipt.
2. In Test Edition, unlock the corresponding space. In **Space settings →
   Privacy & Security**, choose **After 5 minutes** under **Auto-lock**
   while using the Android document picker. Open **Nova Backup → Restore**,
   choose the encrypted archive, and enter its recovery key privately.
   Choose **Validate and preview**. The Test Edition PIN unlocks
   the app. The archive recovery key unlocks the portable backup.
3. Read the verified archive preview. Choose **Restore everything in this
   archive** or apply individual restore sections. Media is copied into
   Test Edition. If a restore stops, use its section history to decide
   which steps still need to finish.
4. Reopen Test Edition after settings restore. Return **Auto-lock** to your
   preferred setting. Check a populated sample of
   the restored data and appearance. From its opening screen, **Preview
   restored Nova Home** shows the two restored layout configurations
   without changing Android's Home role. Use saved widget placements to
   guide any widget setup in that app.
5. Confirm that the everyday NovaOS app still opens with its original
   layout, normal capture and its current settings. Retain the successful
   backup receipt and your restore results.

Build 105 archives can cover only the sections that Build 105 exported.
Use an archive created by Build 106 to rehearse the new Fold layout,
widget placement and workspace appearance sections.

Device-wide integrations and updater networking are disabled in Test
Edition. Android permissions, external app data, existing widget bindings,
keys and credentials require separate setup or stay with the original app.
Test Edition's build artifacts are kept separately from the updater. A
later Test Edition signed with a different test key requires exporting
any test data you want to keep before reinstalling **Test Edition**.
