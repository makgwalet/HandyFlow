package za.co.handyflow.platform.shared;

/**
 * Which kind of token may act as a company user (PLT-01). Every token is signed with the same key, so the kind is decided by the token's own
 * role claim. A guard session token belongs to the guard app only: on a company route it must never be taken for a user, however empty its
 * permissions are, because a route that asks only for "signed in" would then let a guard in.
 */
final class TokenKinds {
    private TokenKinds() {}

    static final String GUARD = "GUARD";
    /** A field worker in an app. It may act as a company user only where the app may, which {@code WorkerApps} decides by the audience. */
    static final String WORKER = "WORKER";

    /** True when a token with this role claim may authenticate as a company user. Tokens with no role are ordinary user tokens. */
    static boolean mayActAsTenantUser(String roleClaim) {
        return !GUARD.equals(roleClaim);
    }
}
