"""Build 105 ABI fixture for the protected 105 -> 106 rehearsal; no signing."""
from hashlib import sha256
from novaos_build100_intake import commit_tree, git, require
from prepare_novaos_build105_rehearsal_fixture import (
    fixture_replacements, historical_adaptations, adapted, VERSION_ADAPTATIONS as PRIOR_ADAPTATIONS,
    FIXTURE, FIXTURE_DIGEST, BUILD_PATH, FIXTURE_PATH, CERTIFICATE, transform,
)

CANDIDATE = "88fd2d80ae1ef844f070fd18cf13e729b21e51f2"
CANDIDATE_TREE = "d015e32604f3a4ed66fd9fbc7ceeb39b27d31c7e"
BASELINE = "3efedd66dcf23c4e96c80fab0ae64397b521fa88"
BASELINE_TREE = "517e07402fbbdd8497bee9f10784453fbef716be"
BASELINE_APK_SHA256 = "97f46c21217482f60f5d8a3be3d310d5250429e6fa3e599a8a5733a633b3faea"
PRIOR_CONTROLS = "3eeb93becb5c2c84c2653263b7480a799b2cf05a"

VERSION_ADAPTATIONS = (
    (b"Build 104 to versionCode 105", b"Build 105 to versionCode 106", 1),
    (b"baselineCode == 104 && candidateCode == 105", b"baselineCode == 105 && candidateCode == 106", 1),
    (b"Build104", b"Build105", 3),
    (b"v2.4.0/", b"v2.5.0/", 1),
    (b"assertEquals(105L,available", b"assertEquals(106L,available", 1),
    (b'assertEquals("2.4.0",available', b'assertEquals("2.5.0",available', 1),
    (b"original=104 candidate=105", b"original=105 candidate=106", 1),
)
ABI_ADAPTATIONS = (
    (b'''        val memory = uk.co.traynor.privategallery.intelligence.IntelligenceMemory(
            true, listOf(uk.co.traynor.privategallery.intelligence.IntelligenceExchange(
                "Synthetic Build 97 question", "Preserve this encrypted answer", false)))
''', b"", 1),
    (b"            workspace.saveMemory(memory)\n", b'''            val memory = uk.co.traynor.privategallery.intelligence.IntelligenceMemory(
                true, listOf(uk.co.traynor.privategallery.intelligence.IntelligenceExchange(
                    "Synthetic Build 97 question", "Preserve this encrypted answer", false)))
            workspace.saveMemory(memory)
''', 1),
    (b"        assertEquals(memory, workspace.memory())\n", b'''        val restored = workspace.memory()
        assertTrue(restored.enabled)
        val exchange = restored.exchanges.single()
        assertEquals("Synthetic Build 97 question", exchange.question)
        assertEquals("Preserve this encrypted answer", exchange.answer)
        assertFalse(exchange.cloud)
        if (!seed) assertNull(exchange.javaClass.getMethod("getProviderChoice").invoke(exchange))
''', 1),
)

def fixture_sources(repo):
    for source, tree in ((CANDIDATE, CANDIDATE_TREE), (BASELINE, BASELINE_TREE)):
        require(commit_tree(repo, source) == tree, "Exact Build 106 fixture Git source differs")
    git(repo, "merge-base", "--is-ancestor", BASELINE, CANDIDATE)
    for filename in ("novaos_build97_gate.py", "novaos_build99_rehearsal.py", "verify_compiled_upgrade1711.py",
                     "prepare_novaos_build105_rehearsal_fixture.py"):
        require((repo / "scripts" / filename).read_bytes() == git(repo, "show", f"{PRIOR_CONTROLS}:scripts/{filename}"),
                f"Historical protected fixture helper differs: {filename}")
    original = git(repo, "show", f"{BASELINE}:{FIXTURE}")
    require(sha256(original).hexdigest() == FIXTURE_DIGEST, "Archived original-key fixture differs")
    build = git(repo, "show", f"{BASELINE}:{BUILD_PATH}")
    prior = adapted(original, (*fixture_replacements(), *historical_adaptations(repo), *PRIOR_ADAPTATIONS))
    revised = adapted(prior, (*VERSION_ADAPTATIONS, *ABI_ADAPTATIONS))
    return dict(zip((FIXTURE_PATH, BUILD_PATH), transform(revised, build), strict=True))
