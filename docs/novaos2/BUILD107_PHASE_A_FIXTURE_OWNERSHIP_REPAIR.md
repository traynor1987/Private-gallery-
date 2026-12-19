# Phase A diagnostic-only fixture ownership repair (inactive)

Run 50514740598 attempt 1, shard 2 job 155867269349, used diagnostic
head 4feff89101d94aca031202fdd900a8f5bbad8d36 and historical source
1f9d67a69c69d468a8b7a75c2c384749bcd08113. WireGuard reported READY.
The onion HTTP fixture failed during register(): inventory() received
PermissionError reading /proc/3921/fd. Identity creation did not complete;
cleanup correctly refused an unverified or unflushed process. The precise
kernel reason for the access denial cannot be established from the logs.

The proposed disposable overlay extends only registration's existing bounded
wait to a PermissionError from a complete descendant scan. Discard all partial
observations and the previous candidate; require two matching complete
observations to establish identity. Persistent denial fails closed, with the
original exception chained. No inaccessible process is skipped. No changes to
inventory, identity fields, output inode verification, pidfd ownership checks,
signal/cleanup logic, historical source, APKs, test selection or release controls.

Local injected-denial tests reproduced failure on unadapted helper; subsequent
local tests pass including persistent denial, ambiguous ownership and partial
scan refusal. These are not hosted proof that the kernel condition recovers.
No workflow retry, new run, production merge, product change or certification
credit is authorized here. The existing one-shot workflow and its guard remain
unchanged; this inactive branch cannot enter that workflow. Review the terminal
result of the original attempt before seeking separate approval for any new
diagnostic admission. Retain all original shard results, including failures.
