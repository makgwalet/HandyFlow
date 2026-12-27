package za.co.handyflow.platform.shared;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.ComposablePointcut;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.UUID;

/**
 * Company-tagged connections, switched by handyflow.rls.session-tenant. By itself this refuses nothing: what the database does with the company is set
 * for each module in hf_rls_modules (V1534). Steps: docs/platform/ROW_LEVEL_SECURITY.md
 */
@Configuration
@ConditionalOnProperty(name = "handyflow.rls.session-tenant", havingValue = "true")
public class TenantSessionConfig {

    /** Wraps the application's data source once. Static so it is created early without dragging the configuration class along. */
    @Bean
    static BeanPostProcessor tenantSessionDataSourcePostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                return wrap(bean);
            }
        };
    }

    static Object wrap(Object bean) {
        if (bean instanceof DataSource ds && !(bean instanceof TenantSessionDataSource)) {
            TenantSessionDataSource wrapped = new TenantSessionDataSource(ds);
            TenantSession.use(wrapped);
            return wrapped;
        }
        return bean;
    }

    /**
     * Work handed to another thread, and events that are sent again after a restart, have no sign-in. They do carry the company, so the connection is told
     * that one. It runs before the listener's own transaction begins. These beans are proxied already, so this makes no new proxies.
     */
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static Advisor companyOfTheEventAdvisor() {
        DefaultPointcutAdvisor a = new DefaultPointcutAdvisor(
                new ComposablePointcut(new AnnotationMatchingPointcut(null, TransactionalEventListener.class, true)).union(new AnnotationMatchingPointcut(null, Async.class, true)),
                (MethodInterceptor) TenantSessionConfig::forCompanyOfTheEvent);
        a.setOrder(Ordered.HIGHEST_PRECEDENCE + 100);
        return a;
    }

    private static Object forCompanyOfTheEvent(MethodInvocation call) throws Throwable {
        UUID company = TenantContext.hasTenant() ? null : companyIn(call.getMethod(), call.getArguments());
        if (company == null) return call.proceed();
        try {
            return TenantSession.company(company, () -> {
                try {
                    return call.proceed();
                } catch (RuntimeException | Error e) {
                    throw e;
                } catch (Throwable e) {
                    throw new Carried(e);
                }
            });
        } catch (Carried e) {
            throw e.getCause();
        }
    }

    /** The company among the arguments: a TenantId, a parameter named tenantId, or an event that has one. */
    static UUID companyIn(Method method, Object[] args) {
        Parameter[] p = method.getParameters();
        for (int i = 0; i < args.length; i++) {
            UUID direct = args[i] instanceof TenantId || "tenantId".equals(p[i].getName()) ? id(args[i]) : null;
            if (direct != null) return direct;
        }
        for (Object arg : args) {
            if (arg == null || !arg.getClass().getName().startsWith("za.co.handyflow.")) continue;
            for (String name : new String[]{"tenantId", "getTenantId"}) {
                try {
                    Method m = arg.getClass().getMethod(name);
                    m.setAccessible(true);
                    UUID found = id(m.invoke(arg));
                    if (found != null) return found;
                } catch (ReflectiveOperationException | RuntimeException ignored) { /* no company under this name */ }
            }
        }
        return null;
    }

    private static UUID id(Object o) {
        if (o instanceof TenantId t) return t.getValue();
        if (o instanceof UUID u) return u;
        if (o instanceof String s) try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
        return null;
    }

    /** Carries a checked exception through a Supplier. */
    private static final class Carried extends RuntimeException {
        Carried(Throwable t) { super(null, t, false, false); }
    }
}
