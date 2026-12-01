package com.nhom10.tmdt.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

@Configuration
public class MigrationConfiguration {
    @Bean
    public Flyway flyway(DataSource dataSource) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .validateOnMigrate(true)
                .load();
    }

    @Bean
    public InitializingBean existingDatabaseMigrations(DataSource dataSource, Flyway flyway) {
        return () -> {
            // DB cũ phải được nâng cấp trước validate/update; DB rỗng cần Hibernate tạo schema nền trước.
            try (var connection = dataSource.getConnection();
                 var tables = connection.getMetaData().getTables(connection.getCatalog(), null, "orders", new String[]{"TABLE"})) {
                if (tables.next()) flyway.migrate();
            }
        };
    }

    @Bean
    public ApplicationRunner migrateNewDatabase(Flyway flyway) {
        return args -> flyway.migrate();
    }

    @Bean
    public static BeanFactoryPostProcessor migrationsBeforeJpa() {
        return beanFactory -> {
            if (beanFactory.containsBeanDefinition("entityManagerFactory")) {
                var definition = beanFactory.getBeanDefinition("entityManagerFactory");
                var dependencies = new java.util.LinkedHashSet<String>();
                if (definition.getDependsOn() != null) java.util.Collections.addAll(dependencies, definition.getDependsOn());
                dependencies.add("existingDatabaseMigrations");
                definition.setDependsOn(dependencies.toArray(String[]::new));
            }
        };
    }
}
