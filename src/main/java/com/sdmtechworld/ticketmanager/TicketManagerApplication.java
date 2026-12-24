package com.sdmtechworld.ticketmanager;

import com.sdmtechworld.ticketmanager.user.AdminBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TicketManagerApplication {
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("bootstrap-admin")) {
            var console = System.console();
            if (args.length != 1 || console == null) {
                throw new IllegalArgumentException("Run bootstrap-admin alone in an interactive terminal");
            }
            try (var context = SpringApplication.run(TicketManagerApplication.class,
                    "--spring.main.web-application-type=none", "--spring.profiles.active=local")) {
                AdminBootstrap.run(context, console);
            }
            return;
        }
        SpringApplication.run(TicketManagerApplication.class, args);
    }
}
