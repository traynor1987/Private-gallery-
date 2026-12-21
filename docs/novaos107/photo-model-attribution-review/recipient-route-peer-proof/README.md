# Recipient route full-source equality review

Development evidence only; no admission, legal disposition, recipient delivery or release.
The primary exact GitLab archive was retrieved and its SHA-256/SHA-512 and COPYING bytes
verified in run 50645387743; public fallback GitHub immutable revision and tree were
retrieved through the GitHub connector. The later source-only reconstruction run
50770569492 matched 591 installed header paths per ABI and observed no covered header
modification. That evidence neither attests the disposed V8 build nor proves all
fallback source file bytes correspond to the primary archive.

This review-only helper adds the missing full route equivalence check. It consumes
the exact primary archive and anonymous shallow bare Git fetch of the pinned fallback
commit. It compares every regular source path, Git blob identity, independent per-file SHA-256 of each route, executable bit,
directory and aggregate byte count. It verifies actual fetched blob contents too.
No checkout or source extraction; no source code is built or executed. Synthetic tests
exercised true equivalence, mismatched data, executability, missing/duplicate file,
path traversal, links, corrupt pins, simulated Git blob hash collision and symlink input both with and without Python
optimization. The CI wrapper is inactive pending independent review; no source archive
or binary will be retained/uploaded. The only resulting artifacts are synthetic test
logs and text receipts (including the 30 exact staged notice SHA-256 values).

## Proposed source-access decision (not approved)

- Keep the current public repositories and immutable upstream routes in the draft
  `Eigen-Source-Availability.txt`; no new public repository or APK publication needed.
- A successful public-route byte comparison would make the existing two retrieval
  routes materially stronger evidence. It is not evidence that a particular end
  recipient accessed them or that the owner assumed a response obligation.
- MPL 2.0 §§3.1–3.2 require covered source to be available under the same source
  rights and recipients to be told a timely reasonable way of obtaining it; see
  https://www.mozilla.org/en-US/MPL/2.0/ . Apache-2.0 §4 covers preservation of applicable
  license/attribution and modification notices; https://www.apache.org/licenses/LICENSE-2.0 .
  These are engineering observations, not a legal opinion.
- Before external distribution, the owner needs to accept a durable fallback if both
  upstream links cease serving source or are inaccessible to a recipient. The existing
  public NovaOS repository's Issues page is a candidate contact route for a source-only
  request; do not open an issue or represent that the owner accepted responsibility
  without an actual decision. Do not request gallery/user data. An independent reviewer
  must record whether the actual proposed route and source scope satisfy obligations.
- Complete the earlier independent decision on exact model checkpoint / prior fine-tune,
  graph/conversion modification attribution, tool/runtime dependency notice coverage
  and the exact owned-runtime review record before setting any canonical pins.
  Where a primary source or upstream lineage cannot be independently resolved, record
  that uncertainty and the review disposition, not a claim of permission.
- Evidence is scoped to public source retrieval and exact staged notice bytes, not
  physical device performance, model accuracy, actual linked V8 source or packaging.
  No changes to pending canonical review, owned runtime production pins, build gates,
  Build106, signing/publication or paid AI.
