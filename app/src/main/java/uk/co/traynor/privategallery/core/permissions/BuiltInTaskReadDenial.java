package uk.co.traynor.privategallery.core.permissions;

import java.util.Objects;

/** Fixed built-in, vault-local Tasks integration scope only. No Android or remote account is inferred. */
public final class BuiltInTaskReadDenial {
    private BuiltInTaskReadDenial() {}

    public static CapabilityDenialStore.Identity identity(LocalCapabilityPolicy.Space owner) {
        return new CapabilityDenialStore.Identity(Objects.requireNonNull(owner), "builtin-vault-profile",
            new LocalCapabilityPolicy.Scope("nova-tasks", "builtin-vault-account", "nova-local",
                LocalCapabilityPolicy.Capability.LOCAL_TASK_READ));
    }
}
