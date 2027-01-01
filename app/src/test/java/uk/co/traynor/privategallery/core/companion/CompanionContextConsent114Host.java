package uk.co.traynor.privategallery.core.companion;
import java.lang.reflect.Method;
public final class CompanionContextConsent114Host {
    public static void main(String[] args) throws Exception {
        Class<?> scope;
        try { scope = Class.forName("uk.co.traynor.privategallery.core.companion.CompanionConsentScope"); }
        catch (ClassNotFoundException absent) { throw new AssertionError("Captured message consent has no separate scope", absent); }
        Object chat = scope.getField("CHAT").get(null);
        Object context = scope.getField("CAPTURED_CONTEXT").get(null);
        Method material = scope.getMethod("bindingMaterial", String.class);
        require(!material.invoke(chat, new Object[]{null}).equals(material.invoke(context, "3:7")), "Legacy chat grant can authorize captured text");
        require(material.invoke(context, new Object[]{null}) == null, "Captured scope without local permission authority");
        require(material.invoke(context, "3:7") != null, "Valid context authority rejected");
        require(!material.invoke(context, "3:7").equals(material.invoke(context, "4:7")), "Local permission revision failed to retire recurring grant");
        require(!material.invoke(context, "3:7").equals(material.invoke(context, "3:8")), "Capture generation failed to retire recurring grant");
        Method automatic = scope.getMethod("allowsAutomatic", String.class, boolean.class);
        require((Boolean) automatic.invoke(context, "ALWAYS_ALLOW", true), "Explicit Always Allow cannot route owner request");
        require((Boolean) automatic.invoke(context, "ALLOW_ONE_HOUR", true), "Timed scoped recurring grant cannot route owner request");
        require(!(Boolean) automatic.invoke(chat, "ALWAYS_ALLOW", true), "Ordinary chat recurring consent bypasses review");
        require(!(Boolean) automatic.invoke(context, "ALWAYS_ALLOW", false), "Background notification can reuse manual context consent");
        for (String status : new String[]{"ASK_EVERY_TIME","FRESH_CONSENT_REQUIRED","REVOKED","UNAVAILABLE","PROVIDER_BLOCKED"})
            require(!(Boolean) automatic.invoke(context, status, true), "Blocked/expired grant admitted: " + status);
        System.out.println("PASS: distinct captured-context grant scope, revision/expiry and explicit request boundaries");
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
