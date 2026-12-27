package za.co.handyflow.platform.shared;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Counts what is really sent to the database, whether it comes from Hibernate or from JdbcTemplate. Add with {@code @Import(QueryCounter.class)}.
 * The statement that tells a connection its company is not counted.
 */
@TestConfiguration
public class QueryCounter {

    private static final ThreadLocal<List<String>> SENT = new ThreadLocal<>();

    @Bean static BeanPostProcessor countingDataSource() {
        return new BeanPostProcessor() {
            @Override public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof DataSource ds && !(bean instanceof Counting) ? new Counting(ds) : bean;
            }
        };
    }

    /** The statements that this thread sent while the work ran. */
    public static List<String> of(Runnable work) {
        List<String> sent = new ArrayList<>();
        SENT.set(sent);
        try { work.run(); } finally { SENT.remove(); }
        return sent;
    }

    static class Counting extends DelegatingDataSource {
        Counting(DataSource target) { super(target); }

        @Override public Connection getConnection() throws SQLException {
            Connection real = super.getConnection();
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (p, method, args) -> {
                Object result = call(real, method, args);
                return result instanceof PreparedStatement ps ? counting(ps, (String) args[0]) : result;
            });
        }

        private static PreparedStatement counting(PreparedStatement real, String sql) {
            return (PreparedStatement) Proxy.newProxyInstance(Counting.class.getClassLoader(), new Class<?>[]{PreparedStatement.class}, (p, method, args) -> {
                if (method.getName().startsWith("execute") && SENT.get() != null && !sql.contains("app.tenant_id")) SENT.get().add(sql);
                return call(real, method, args);
            });
        }

        private static Object call(Object real, java.lang.reflect.Method method, Object[] args) throws Throwable {
            try { return method.invoke(real, args); } catch (InvocationTargetException e) { throw e.getCause(); }
        }
    }
}
