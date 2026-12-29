"""Draft Build 112 rehearsal-only evidence pins. None values deliberately fail closed.
No product merge, production authorization, signing, or publication.
"""
CANDIDATE = '6035995aec007c5409b880e6d288274bbe933dfc'
CANDIDATE_TREE = '4f5339266b7a8fd6a5b1f39be138b304d2e827ee'
BASELINE = 'a2d2585e4e6e0df76c66400dc3de24e21a1170c1'
PUBLISHED_BASELINE = BASELINE
BASELINE_PRODUCT = '4b013c94dd9a36e9f020c875e4bbbed926a2c334'
BASELINE_TREE = '98dac4bf01a4f76cd72c18fa08472427fe307af8'
BASELINE_SHA256 = 'efde3262948039f9a607a47c7a0b3ddb1ed943c8264145ca51c938c4ec7f7b7e'
CERTIFICATE = '94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17'

PREP_RUN = 52601417913
PREP_SOURCE = 'e90114661dba959b7df9dc2ad50c19e70eb3933d'
PREP_TREE = '99f7567a83cd6e5dce497ecf3c4f7496e076572d'
PREP_BRANCH = 'diagnostic/novaos112-unsigned-v3-retained'
PREP_WORKFLOW_ID = 473105406
PREP_WORKFLOW = '.github/workflows/novaos112-unsigned-production-equivalent.yml'
APP_JOB = 162768002675
APP_ARTIFACT = 18180162684
APP_ARCHIVE_SIZE = 224172466
APP_ARCHIVE = '159b606ab8e211f1983fdea87fb256144edbecadc40f97e755b0b3be1c7468de'
APP_SHA256 = '85a81e3e0f708f871a43e7d175115ea1785e87bfc1b681faa7a73389e4077cc1'
APP_BYTES = 224172320
APP_RECEIPT = '63027e0c5e9cb1c0267d3907556de178bb36693676585f9d7eaf3504aa9c6ca2'
PRODUCER_RECEIPT = '3a071eafe17bf0115bccf31f3048de68c6980cf6d4971584acb261c770199611'
TEXT_ARTIFACT = 18179783461
TEXT_ARCHIVE = '4e5e7895b9f8781ef02018c02327c1c8ce2f98ac4c7de137e500618fce485621'
TEXT_ARCHIVE_SIZE = 4724
DERIVATIVE = '83df7588081270eef59d59833479049ccfd939bb'
EXPECTED_MANIFEST = '575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff'
MERGED_MANIFEST = '46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156'
MANIFEST_DECLARATIONS = 77
RUNTIME_AAR = '8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e'

FIXTURE_RUN = 52601207824
FIXTURE_SOURCE = 'dd8b7f902bf1afee4ceeb56f861256429fde67fc'
FIXTURE_TREE = '75102a7d8725556d53d2aa793865c76a25ccaf82'
FIXTURE_BRANCH = 'diagnostic/novaos112-rehearsal-fixture-once'
FIXTURE_WORKFLOW_ID = 473455171
FIXTURE_WORKFLOW = '.github/workflows/novaos112-rehearsal-fixture.yml'
FIXTURE_JOB = 162767292806
FIXTURE_ARTIFACT = 18179007499
FIXTURE_ARCHIVE_SIZE = 5074446
FIXTURE_ARCHIVE = 'f7914a31d2fd6ecbf28ff3acc76c2331c027547cf50690e52848e1960e58bd27'
FIXTURE_SHA256 = 'c5647116432b893c7ee57cc294ce2c2fc3eeceff56e1ed6cf4cd19d7003fb6e0'
FIXTURE_RECEIPT = '7d790ffa3a302e0fef5d9286263f6ad8dc8548ce22d426c2b4a585b9944613f2'
FIXTURE_PRIOR_CONTROLS = 'f8ea05fac160e3060f0f09800aae381cb7197c6e'
FIXTURE_PRIOR_SHA256 = '2c251f0c0274eb00b22251973b13639edb47a86e69e7b38304248c95c780996a'
FIXTURE_107_SHA256 = '24fbabee059c7ee16bed43944262c302b169cd96e57d9691fd682b89aa51cd9d'
FIXTURE_108_SHA256 = '365ec05336e5eab064d20d5c1e31787c471042f1d91f5ea7a355d1b5c8a20b71'
FIXTURE_109_SHA256 = 'c881690527526d2b2c76773067a8dcd3bfc1d523af28cca224c16981e5806a34'
FIXTURE_110_SHA256 = '17b37cba965db797ffbd2fee9c8f46cecbc6da4903213b1cc8bb331974991a89'
FIXTURE_111_SHA256 = '31a974fc32dd15d68a3f160dbdfa7ce0c3e4e91cb151249587a0ef8fc39968db'
FIXTURE_SOURCE_SHA256 = 'c73d5ecc44861ee4ff1e60598f1a87cab369bb1c110250e9420335df67456ba1'
FIXTURE_BASELINE_GRADLE = 'ab0ba7a6a1e81c623bb8ccd2da0785508c8e8289565592de84f020f0cb0e564b'
FIXTURE_TRANSFORMED_GRADLE = '571a065512188544645ba31c1a51c4762af4ddf49f6c884313b4c3bebacc15b0'

# This independent live receipt passed EVIDENCE ONLY. The normal aggregate did not pass.
MIXED_RUN = 52602402576
MIXED_WORKFLOW_ID = 473462494
MIXED_WORKFLOW = '.github/workflows/novaos112-mixed-evidence-admission.yml'
MIXED_BRANCH = 'review/novaos112-mixed-evidence-admission-v1'
MIXED_SOURCE = '568698ea2ea43d47c2d606129ec4faa4b1e2d6bf'
MIXED_TREE = '4a87a4ef0b30b8b171f9c4cbee57c83cac046ad8'
MIXED_JOB = 162771368738
MIXED_ARTIFACT = 18178829135
MIXED_ARCHIVE_SIZE = 5821
MIXED_ARCHIVE = 'eda6290463a333793bb8d7593e8e68ced9d2b19b10bd6046819815752ae27372'
MIXED_RECEIPT = 'a8c7454220420c54c818dbbeeefd29bd385f5c4690f7401bbfd327e7428cdee4'
MIXED_RECEIPT_BYTES = 18407
NORMAL_RUN = 52556203433
NORMAL_WORKFLOW_ID = 447771784
NORMAL_WORKFLOW = '.github/workflows/novaos-security-shards.yml'
NORMAL_BRANCH = 'review/novaos-build112-certified-security-v1'
NORMAL_SOURCE = '75add727673a17ea3704eabe88094828d80b9a87'
NORMAL_TREE = 'b6b56a5447adafb6283f224015bb5e8a58a984a3'
RECOVERY_RUN = 52591506689
RECOVERY_WORKFLOW_ID = 473363462
RECOVERY_WORKFLOW = '.github/workflows/novaos112-shard8-recovery.yml'
RECOVERY_BRANCH = 'diagnostic/novaos112-shard8-recovery-v1'
RECOVERY_SOURCE = 'ebf13b7835d474bd04850643b352a7b6e1cfebf2'
RECOVERY_TREE = 'c73172b19edcd0a5a036369f535efcb61bdad7d4'
DIAGNOSTIC_RUN = 52579371569
DIAGNOSTIC_WORKFLOW_ID = 473323575
DIAGNOSTIC_WORKFLOW = '.github/workflows/novaos112-shard8-selector-diagnostic.yml'
DIAGNOSTIC_BRANCH = 'review/novaos112-shard8-offline-diagnostic'
DIAGNOSTIC_SOURCE = '06d78057e06f8da6da9cebbea7014dd0e59fd176'
DIAGNOSTIC_TREE = '0f1352cd9b29cf02e41ebd1049cf206d87fa5047'
CORRECTION = 'e47a1f00901f1d2a614adba7b4ea0ed80f534255'
CORRECTION_TREE = 'b87b88caeadc83296ca5273331f2fa0491ca46b0'
NORMAL_ORIGINAL_AGG_JOB = 162652607552
NORMAL_RETRY_AGG_JOB = 162686169162
NORMAL_FAILED_SHARD8 = ((1, 162626986538), (2, 162659814379))
NORMAL_OTHER_FAILED = ((1, 2, 162626986427), (1, 7, 162626986363))
MIXED_ANDROID = 1729
MIXED_JVM = 1346
MIXED_RETAINED_ANDROID = 1499
MIXED_RECOVERED_ANDROID = 230

MIXED_INVENTORY = {'android_case_set_sha256': '30f2845ce9bf2b1def8f30b183fed8eed541aadc86b9da576f26b17e22a68d50',
 'jvm_case_set_sha256': '08d93e98cb7f49482683d5b4ce22c2ea3c7eb72ac45ab6fb728b0ade33448c63',
 'recovered_android': 230,
 'retained_android': 1499,
 'unique_android': 1729,
 'unique_jvm': 1346}

NORMAL_SCOPE = {'app_sha256': 'de2544df69374439a459f55a8898fe9336130b1fb98d7737a1d694efad1fde9c',
 'baseline_sha256': 'a2158f524979aea67b7b15bd882f209fe98152031ffb5f81a381a9ad6b721917',
 'build111_inventory_sha256': '9876c27a79fc32dd5b870db0f86d5cb20a5cfefab736b8f245b550b36befe881',
 'discovery_sha256': 'ff0e2fd86ff8396799a7c73b914e97f0ee29dd13f473f1f209f81b45ed6ecb12',
 'instrumentation_sha256': '3f500d68dff7e11125a328a3385ee64f84bae90f3cf34f67192483364cb9a886',
 'model_admission_sha256': '86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94',
 'model_package_receipt_sha256': '818b721dc99d3e54cae5e9f2d50c903d446b8c06ba7125349784b255acdb1bf1',
 'product_source': '6035995aec007c5409b880e6d288274bbe933dfc',
 'product_tree': '4f5339266b7a8fd6a5b1f39be138b304d2e827ee',
 'qualification_pin_sha256': 'a582b5c932f01e4c2edc7c671549de7d548134b8665775c665a645a9b379de66',
 'required_inventory_sha256': '773774e5b090dba9aa1e797368fd83d4004aabd9d7cb48fdb7294901937640cd',
 'runtime_aar_sha256': '8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e',
 'scope_sha256': '6e52f11bdbedabcd547af63376d4ed03d75fc1afb8997ecc93c5a5b15d5d3607',
 'toolchain_sha256': '0c0daee69bcd3444f235c7e1fb564e9b8acdfe591112c7c74bc85c4404beef69'}

NORMAL_RETAINED = [{'android_cases': 286,
  'attempt': 1,
  'case_set_sha256': 'fa036a641ec7b6b847555a2c4f355f960205fc77c21dca30dd20f7baa07c7a5d',
  'file_manifest_count': 4042,
  'id': 18165125620,
  'job_attempt': 1,
  'job_id': 162626986468,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-1-attempt-1',
  'sha256': 'dff6629f172a37c91947848784bd143b2af77bab5d407cfc4f12eb181fed7940',
  'shard': 1},
 {'android_cases': 136,
  'attempt': 2,
  'case_set_sha256': 'c7199aa1a96e31526e26f51b305b3d10e1f9721fd226d3f549939416854daa71',
  'file_manifest_count': 390,
  'id': 18166599613,
  'job_attempt': 2,
  'job_id': 162659814113,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-2-attempt-2',
  'sha256': '9e69b48a2f018db0718731538ff8d852c4654c8188281ace380af5e34518d379',
  'shard': 2},
 {'android_cases': 193,
  'attempt': 1,
  'case_set_sha256': 'c2631a7c2ceb045687b5a5c972268a20c8b35c7a2137451daa347cfa5db730c6',
  'file_manifest_count': 356,
  'id': 18164241351,
  'job_attempt': 1,
  'job_id': 162626986459,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-3-attempt-1',
  'sha256': '4a899007e3fcdd8d161e9d247e0fca4b6c81f078c78e69a0ef29a9c64175b768',
  'shard': 3},
 {'android_cases': 195,
  'attempt': 1,
  'case_set_sha256': 'f065537234427fd8d56fe090d350866227395db0dfb5e3f3fbb7ce7928cb668f',
  'file_manifest_count': 360,
  'id': 18163243046,
  'job_attempt': 1,
  'job_id': 162626987528,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-4-attempt-1',
  'sha256': '2666f1fb09758561d4a7aeaba9847531184e1964572d434d4b905a2ec20c9aca',
  'shard': 4},
 {'android_cases': 244,
  'attempt': 1,
  'case_set_sha256': '401cf182a2c1e507a4bc6218cbc88b7769741259c448449a79fba09dff64c001',
  'file_manifest_count': 411,
  'id': 18164771829,
  'job_attempt': 1,
  'job_id': 162626986441,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-5-attempt-1',
  'sha256': '50657b38ce6a27326eff6ed1d5b42593996161f35128f4ea1d65f75e11a226fc',
  'shard': 5},
 {'android_cases': 194,
  'attempt': 1,
  'case_set_sha256': 'd98759475d6357d7da13ef64a90ca6af5e0f38ad68560a5570f68a7ca4fb6c4c',
  'file_manifest_count': 274,
  'id': 18165285155,
  'job_attempt': 1,
  'job_id': 162626986420,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-6-attempt-1',
  'sha256': '8245729faf44452ca250b4cdaa7b6ba576cd3c4e94caf081f218045b81b9bd94',
  'shard': 6},
 {'android_cases': 251,
  'attempt': 2,
  'case_set_sha256': '5c9cac51ae1c2a472c7e1755ccd97ed32471d38caba69a7ce45b1aa13b7f3d05',
  'file_manifest_count': 331,
  'id': 18166544885,
  'job_attempt': 2,
  'job_id': 162659814124,
  'job_steps_verified': True,
  'name': 'novaos-security-shard-7-attempt-2',
  'sha256': '614934e90524fca626f58a01cb347952763a9edd561e564d908c8e97e16dfff4',
  'shard': 7}]

MIXED_LIVE_WITNESSES = [{'archive_sha256': 'f83a756a83ab98347d607c2c115e4911bd91ef97a4ba4a3142218ed9881b97d5',
  'artifact_id': 18160708243,
  'attempt': 1,
  'job_id': 162611189521,
  'run_id': 52556203433,
  'size_bytes': 127947232,
  'upload_log_witness_sha256': '20c0eaa609a782c1926f4426420365478364542459c077a343b5396d7d051c97',
  'upload_step': 'Retain shared security inputs'},
 {'archive_sha256': '39de07109732ee2e2d98d079238df668e83bcfac245d6da2be6052a13900f602',
  'artifact_id': 18162035541,
  'attempt': 1,
  'job_id': 162622876903,
  'run_id': 52556203433,
  'size_bytes': 29784,
  'upload_log_witness_sha256': '909e41c705ad820eb877b6b23912d18041f8c94276c7982c72ab372a239ed605',
  'upload_step': 'Retain recipient diagnostic proof'},
 {'archive_sha256': 'dff6629f172a37c91947848784bd143b2af77bab5d407cfc4f12eb181fed7940',
  'artifact_id': 18165125620,
  'attempt': 1,
  'job_id': 162626986468,
  'run_id': 52556203433,
  'size_bytes': 6410762,
  'upload_log_witness_sha256': '53426d5196120d96ad2f7abab49c11dff5f79326f914642af0c8ea54ca848cfd',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '9e69b48a2f018db0718731538ff8d852c4654c8188281ace380af5e34518d379',
  'artifact_id': 18166599613,
  'attempt': 2,
  'job_id': 162659814113,
  'run_id': 52556203433,
  'size_bytes': 14316722,
  'upload_log_witness_sha256': '1db70804d29e7d5d320280088b6574cc8857dad42b53d7a94ef2ab4ae4b6c3dd',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '4a899007e3fcdd8d161e9d247e0fca4b6c81f078c78e69a0ef29a9c64175b768',
  'artifact_id': 18164241351,
  'attempt': 1,
  'job_id': 162626986459,
  'run_id': 52556203433,
  'size_bytes': 5720731,
  'upload_log_witness_sha256': 'fba73da8f58139011226a04aa3e7aa84d82e21c745efcff7d3594ddc8fdae509',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '2666f1fb09758561d4a7aeaba9847531184e1964572d434d4b905a2ec20c9aca',
  'artifact_id': 18163243046,
  'attempt': 1,
  'job_id': 162626987528,
  'run_id': 52556203433,
  'size_bytes': 5154226,
  'upload_log_witness_sha256': 'ece13e6e1341986a713c4d855a0e2c4108487c832487c4ada6909ef61206491f',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '50657b38ce6a27326eff6ed1d5b42593996161f35128f4ea1d65f75e11a226fc',
  'artifact_id': 18164771829,
  'attempt': 1,
  'job_id': 162626986441,
  'run_id': 52556203433,
  'size_bytes': 3518483,
  'upload_log_witness_sha256': '5bffce3d6e4314ffca8461601a865fc6a065f5794ddf5c947f7f9000250985d5',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '8245729faf44452ca250b4cdaa7b6ba576cd3c4e94caf081f218045b81b9bd94',
  'artifact_id': 18165285155,
  'attempt': 1,
  'job_id': 162626986420,
  'run_id': 52556203433,
  'size_bytes': 2922925,
  'upload_log_witness_sha256': '5dbd3c661d8799623d2749e51aa77d4a19b0a26f5d10bfb498f46a63865a0aaf',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '614934e90524fca626f58a01cb347952763a9edd561e564d908c8e97e16dfff4',
  'artifact_id': 18166544885,
  'attempt': 2,
  'job_id': 162659814124,
  'run_id': 52556203433,
  'size_bytes': 3269589,
  'upload_log_witness_sha256': '2b94406df3ee8f71dc2e3ef191382f95dd2a2df29c4f5cac1da8475966fd5f7b',
  'upload_step': 'Retain shard evidence'},
 {'archive_sha256': '95e141d9b4e4f32d442bda08a6ede82647cadc46420eaf0033bc13e5848e37ae',
  'artifact_id': 18171071105,
  'attempt': 1,
  'job_id': 162691954628,
  'run_id': 52579371569,
  'size_bytes': 3116,
  'upload_log_witness_sha256': '61d868f8fcc2c41f89a49c02b76d13cdfc146d009b46519c06fcd3b1fd2a3259',
  'upload_step': 'Retain sanitized diagnostic metadata'},
 {'archive_sha256': '2622f9fdd5ed1bb26986ff99b6cb550917bcfa800880c3dbdc0abce9ace7c7ba',
  'artifact_id': 18178007953,
  'attempt': 1,
  'job_id': 162733991164,
  'run_id': 52591506689,
  'size_bytes': 3952260,
  'upload_log_witness_sha256': '9490f9e475f175f1a466c8ebbdf5bc9d58de5733e724bc2a36a56cc701620d2d',
  'upload_step': 'Retain distinct recovered shard 8 evidence'}]

MIXED_LIVE_ATTEMPTS = [{'attempt': 1, 'conclusion': 'failure', 'head_sha': '75add727673a17ea3704eabe88094828d80b9a87', 'run_id': 52556203433},
 {'attempt': 2, 'conclusion': 'failure', 'head_sha': '75add727673a17ea3704eabe88094828d80b9a87', 'run_id': 52556203433},
 {'attempt': 1, 'conclusion': 'success', 'head_sha': 'ebf13b7835d474bd04850643b352a7b6e1cfebf2', 'run_id': 52591506689},
 {'attempt': 1, 'conclusion': 'success', 'head_sha': '06d78057e06f8da6da9cebbea7014dd0e59fd176', 'run_id': 52579371569}]

MIXED_CORRECTION = {'diagnostic_artifact': 18171071105,
 'diagnostic_job': 162691954628,
 'diagnostic_run': 52579371569,
 'diagnostic_sha256': '95e141d9b4e4f32d442bda08a6ede82647cadc46420eaf0033bc13e5848e37ae',
 'diagnostic_source': '06d78057e06f8da6da9cebbea7014dd0e59fd176',
 'source': 'e47a1f00901f1d2a614adba7b4ea0ed80f534255',
 'test': 'uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#stopDuringInFlightReviewRetainsJournalWhenClearFailsAndAllowsExplicitRetry',
 'tree': 'b87b88caeadc83296ca5273331f2fa0491ca46b0'}

MIXED_RECOVERY_EXECUTION = {'attempt': 1,
 'branch': 'diagnostic/novaos112-shard8-recovery-v1',
 'run_id': 52591506689,
 'source': 'ebf13b7835d474bd04850643b352a7b6e1cfebf2',
 'tree': 'c73172b19edcd0a5a036369f535efcb61bdad7d4'}

MIXED_RECOVERY_CASESET = '5647cdf39b39521899ff38b7b9c5dc5fe3f1828dc608c466dff60c6323f027e3'

MIXED_RECOVERY_ARTIFACT = 18178007953

MIXED_RECOVERY_ARCHIVE = '2622f9fdd5ed1bb26986ff99b6cb550917bcfa800880c3dbdc0abce9ace7c7ba'

MIXED_ORIGINAL_PIN_DIGEST = '0e3f6119048ba30abd9eab9064730c86bf0e080d6f0251c630181f75645a151a'

MIXED_REVIEW_COMMENT = 8197751134

PREPARATION_EVIDENCE = (APP_ARCHIVE, FIXTURE_ARCHIVE, TEXT_ARCHIVE, MIXED_ARCHIVE, MIXED_RECEIPT)

# Live separately pinned Git lineage: exact normal product, correction, diagnostic, recovery and evidence-only overlay.
ORIGIN_COMMIT_CHAIN = (
    (NORMAL_SOURCE, NORMAL_TREE, CANDIDATE),
    (CORRECTION, CORRECTION_TREE, NORMAL_SOURCE),
    (DIAGNOSTIC_SOURCE, DIAGNOSTIC_TREE, CORRECTION),
    ('8e81be82f0efefa9d4cd509c928b05439b670283', '7493020d7e7e679be3f342c029600f34a26300d4', CORRECTION),
    ('c3af7f795ec3d55bd74f371404f8a5b429ace753', 'a88e6937c02fa961b4b44000033f6a714e2f9242', '8e81be82f0efefa9d4cd509c928b05439b670283'),
    (RECOVERY_SOURCE, RECOVERY_TREE, 'c3af7f795ec3d55bd74f371404f8a5b429ace753'),
    (MIXED_SOURCE, MIXED_TREE, RECOVERY_SOURCE),
)
