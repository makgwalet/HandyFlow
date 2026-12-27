package za.co.handyflow.platform.shared;

import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Tells each connection, as it is taken from the pool, which company it works for (app.tenant_id) and whether it is a cross-company job
 * (app.rls_bypass), so the database's row-level security (V1534) can hold the line even if a query forgets its tenant filter.
 * <p>
 * Both settings are written every time, even when empty, so a connection can never carry the previous user's company.
 * The same statement picks up what the database noted during the connection's previous use (app.rls_seen) and passes it to {@link RlsFindings}.
 * Only used when handyflow.rls.session-tenant is true (see TenantSessionConfig).
 */
public class TenantSessionDataSource extends DelegatingDataSource {

    /** The old values are read before the new ones are written: a select list is worked out from left to right. */
    static final String TELL = """
            SELECT current_setting('app.rls_seen', true), current_setting('app.rls_caller', true), set_config('app.tenant_id', ?, false),
                   set_config('app.rls_bypass', ?, false), set_config('app.rls_seen', '', false), set_config('app.rls_caller', ?, false)""";

    public TenantSessionDataSource(DataSource target) { super(target); }

    @Override public Connection getConnection() throws SQLException { return told(super.getConnection()); }

    @Override public Connection getConnection(String username, String password) throws SQLException { return told(super.getConnection(username, password)); }

    private static Connection told(Connection c) throws SQLException {
        try {
            tell(c, TenantSession.current(), RlsFindings.caller());
            return c;
        } catch (SQLException | RuntimeException e) {
            // A connection that could not be told must not be used: it might still carry another company's id.
            try { c.close(); } catch (SQLException ignored) { /* the original failure is the one to report */ }
            throw e;
        }
    }

    /** @param caller who asked for the connection; null keeps the name that is there, for a transaction that is only told a new company */
    static void tell(Connection c, TenantSession.State s, String caller) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(caller != null ? TELL : TELL.replace("set_config('app.rls_caller', ?, false)", "1"))) {
            ps.setString(1, s.tenantId());
            ps.setString(2, s.bypass() ? "on" : "off");
            if (caller != null) ps.setString(3, caller);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) RlsFindings.add(rs.getString(1), rs.getString(2));
            }
        }
    }
}
