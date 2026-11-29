package ru.mirea.rentalmarketplace;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RentalMarketplaceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RentalMarketplaceApplication.class, args);
    }
}
