package com.moham.cv_analyzer.support;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import javax.sql.DataSource;

/**
 * Registered for every Spring application started on the test classpath
 * (see {@code META-INF/spring.factories}). It stops a context before Flyway or
 * Hibernate can open a connection to the Compose database.
 *
 * <p>The check runs as a {@link BeanFactoryPostProcessor}, which is after all
 * property sources (including {@code @DynamicPropertySource}) are in place and
 * before any bean is created. Contexts without a {@link DataSource} bean, such
 * as {@code @WebMvcTest} slices, are not checked.
 */
public class ComposeDatabaseGuardInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        context.addBeanFactoryPostProcessor(beanFactory -> {
            boolean hasDataSource =
                    beanFactory.getBeanNamesForType(DataSource.class, true, false).length > 0;
            if (hasDataSource) {
                ComposeDatabaseGuard.assertNotComposeDatabase(
                        context.getEnvironment().getProperty("spring.datasource.url"));
            }
        });
    }
}
