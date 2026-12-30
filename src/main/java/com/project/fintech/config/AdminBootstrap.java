package com.project.fintech.config;

import com.project.fintech.entity.RoleName;
import com.project.fintech.entity.User;
import com.project.fintech.repository.RoleRepository;
import com.project.fintech.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** Creates the first ADMIN from ADMIN_EMAIL / ADMIN_PASSWORD (environment), never from hard-coded values. */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminProperties properties;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrap(AdminProperties properties, UserRepository userRepository, RoleRepository roleRepository,
                          PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (properties.email() == null || properties.email().isBlank()
                || properties.password() == null || properties.password().isBlank()) {
            log.info("ADMIN_EMAIL/ADMIN_PASSWORD not set - no admin user created");
            return;
        }
        String email = properties.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            return;
        }
        User admin = new User(email, passwordEncoder.encode(properties.password()), "System Administrator", null);
        admin.addRole(roleRepository.findByName(RoleName.ROLE_ADMIN).orElseThrow());
        admin.addRole(roleRepository.findByName(RoleName.ROLE_USER).orElseThrow());
        userRepository.save(admin);
        log.info("Created admin user {}", email);
    }
}
