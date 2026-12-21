package com.text2sql;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Profiles;

@SpringBootApplication
@ConfigurationPropertiesScan
public class Text2SqlApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(Text2SqlApplication.class, args);
        // The eval profile is a batch job: once EvalRunner has finished, shut down with its exit code.
        if (context.getEnvironment().acceptsProfiles(Profiles.of("eval"))) {
            System.exit(SpringApplication.exit(context));
        }
    }
}
