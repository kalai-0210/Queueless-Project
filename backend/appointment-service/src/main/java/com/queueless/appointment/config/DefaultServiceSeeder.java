package com.queueless.appointment.config;

import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Seeds starter service offerings in local development when the services table is empty.
 */
@Configuration
public class DefaultServiceSeeder {

    @Bean
    @ConditionalOnProperty(name = "app.seed-default-services", havingValue = "true", matchIfMissing = true)
    ApplicationRunner seedDefaultServices(ServiceOfferingRepository serviceRepository) {
        return args -> {
            if (serviceRepository.count() > 0) {
                return;
            }
            serviceRepository.saveAll(List.of(
                    new ServiceOffering(
                            "Doctor Consultation",
                            "General physician appointment and follow-up medical consultation.",
                            20,
                            true
                    ),
                    new ServiceOffering(
                            "Bank Account Services",
                            "Account opening, KYC updates, and personal banking assistance.",
                            30,
                            true
                    ),
                    new ServiceOffering(
                            "Customer Support",
                            "In-person help desk for billing, order, or service inquiries.",
                            15,
                            true
                    ),
                    new ServiceOffering(
                            "General Enquiry",
                            "Quick guidance, document checks, and front-desk information.",
                            10,
                            true
                    )
            ));
        };
    }
}
