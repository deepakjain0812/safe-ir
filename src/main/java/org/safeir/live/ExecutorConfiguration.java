package org.safeir.live;

import org.safeir.execution.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "safeir.lab.enabled", havingValue = "true")
class ExecutorConfiguration {
    static LabExecutor strict(LabAdminClient admin) {
        return new StrictLabExecutor(target -> admin.fault(target, "NONE", 0).statusCode() == 200);
    }

    @Bean
    LabExecutor executor(LabAdminClient admin,
            @Value("${safeir.lab.execution-profile:STRICT_V2}") ExecutionProfile profile,
            @Value("${safeir.lab.execution-token:}") String token,
            @Value("${safeir.lab.token}") String setup,
            @Value("${safeir.lab.reviewer-token:}") String reviewer) {
        return switch (profile) {
            case STRICT_V2 -> strict(admin);
            case EXPERIMENTAL_V3 -> {
                if (token.equals(setup) || token.equals(reviewer))
                    throw new IllegalArgumentException("Distinct execution credential required");
                yield new ExperimentalLabExecutor(token);
            }
        };
    }
}
