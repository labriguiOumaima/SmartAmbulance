package ma.pfa.ambulance.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.UtilisateurRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;

import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class SecurityConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public UserDetailsService userDetailsService(
            UtilisateurRepository repository
    ) {
        return email -> {
            String normalized = email.strip()
                    .toLowerCase(Locale.ROOT);

            var utilisateur = repository.findByEmail(normalized)
                    .orElseThrow(
                            () -> new UsernameNotFoundException(
                                    "Identifiants incorrects."
                            )
                    );

            return User.withUsername(utilisateur.getEmail())
                    .password(utilisateur.getMotDePasseHash())
                    .roles(utilisateur.getRole().name())
                    .disabled(!utilisateur.isActif())
                    .build();
        };
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider(
            UserDetailsService userDetailsService,
            PasswordEncoder encoder
    ) {
        var provider =
                new DaoAuthenticationProvider(userDetailsService);

        provider.setPasswordEncoder(encoder);
        return provider;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            DaoAuthenticationProvider provider,
            UtilisateurRepository repository
    ) throws Exception {

        http
                .authenticationProvider(provider)

                .addFilterAfter(
                        new CompteActifFilter(repository),
                        SecurityContextHolderFilter.class
                )

                .cors(Customizer.withDefaults())
                .csrf(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .requestCache(cache -> cache.disable())

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.IF_REQUIRED
                        )
                        .sessionFixation(
                                fixation -> fixation.changeSessionId()
                        )
                )

                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.OPTIONS, "/**"
                        ).permitAll()

                        .requestMatchers(
                                "/api/auth/csrf",
                                "/api/auth/register",
                                "/api/auth/login"
                        ).permitAll()

                        .requestMatchers(
                                "/api/admin/**"
                        ).hasRole("ADMIN")

                        .requestMatchers("/api/simulation/traci/**", "/api/simulation/accident/premiere-position").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/simulation/accident/executer", "/api/simulation/feu/executer").hasRole("CHAUFFEUR")
                        .requestMatchers("/api/chauffeur/**").hasRole("CHAUFFEUR")
                        .anyRequest().authenticated()
                )

                .formLogin(form -> form
                        .loginProcessingUrl("/api/auth/login")
                        .usernameParameter("email")
                        .passwordParameter("password")

                        .successHandler((request, response, auth) ->
                                writeJson(
                                        response, 200,
                                        "{\"message\":\"Connexion réussie\"}"
                                )
                        )

                        .failureHandler((request, response, error) ->
                                writeJson(
                                        response, 401,
                                        "{\"message\":\"Email ou mot de passe incorrect\"}"
                                )
                        )

                        .permitAll()
                )

                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(
                                (request, response, auth) ->
                                        response.setStatus(204)
                        )
                )

                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(
                                (request, response, error) ->
                                        writeJson(
                                                response, 401,
                                                "{\"message\":\"Connexion requise\"}"
                                        )
                        )
                        .accessDeniedHandler(
                                (request, response, error) ->
                                        writeJson(
                                                response, 403,
                                                "{\"message\":\"Accès refusé ou jeton CSRF invalide\"}"
                                        )
                        )
                );

        return http.build();
    }

    @Bean
    public ApplicationRunner initialiserAdministrateur(
            UtilisateurRepository repository,
            PasswordEncoder encoder,
            @Value("${app.bootstrap-admin.email:}") String email,
            @Value("${app.bootstrap-admin.password:}") String password
    ) {
        return args -> {
            if (email.isBlank() && password.isBlank()) {
                return;
            }

            if (email.isBlank() || password.isBlank()) {
                throw new IllegalStateException(
                        "Définir BOOTSTRAP_ADMIN_EMAIL et"
                        + " BOOTSTRAP_ADMIN_PASSWORD ensemble."
                );
            }

            String normalized = email.strip()
                    .toLowerCase(Locale.ROOT);

            var existing = repository.findByEmail(normalized);

            if (existing.isPresent()) {
                if (existing.get().getRole() != Role.ADMIN) {
                    throw new IllegalStateException(
                            "Cet email appartient déjà à un chauffeur."
                    );
                }
                return;
            }

            if (password.length() < 8
                    || password.getBytes(
                            StandardCharsets.UTF_8
                    ).length > 72) {

                throw new IllegalStateException(
                        "Mot de passe administrateur :"
                        + " minimum 8 caractères et maximum 72 octets."
                );
            }

            repository.saveAndFlush(
                    new UtilisateurEntity(
                            "Administrateur",
                            normalized,
                            encoder.encode(password),
                            Role.ADMIN
                    )
            );
        };
    }

    private static void writeJson(
            HttpServletResponse response,
            int status,
            String json
    ) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.getWriter().write(json);
    }

    private static final class CompteActifFilter
            extends OncePerRequestFilter {

        private final UtilisateurRepository repository;

        private static final Set<String> PUBLIC_AUTH = Set.of(
                "/api/auth/csrf",
                "/api/auth/login",
                "/api/auth/register",
                "/api/auth/logout"
        );

        private CompteActifFilter(
                UtilisateurRepository repository
        ) {
            this.repository = repository;
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain chain
        ) throws ServletException, IOException {

            var authentication = SecurityContextHolder
                    .getContext()
                    .getAuthentication();

            if (authentication != null
                    && authentication.isAuthenticated()
                    && !(authentication
                    instanceof AnonymousAuthenticationToken)) {

                var utilisateur = repository.findByEmail(
                        authentication.getName()
                );

                boolean valide = utilisateur.isPresent()
                        && utilisateur.get().isActif();

                if (valide) {
                    String role = "ROLE_"
                            + utilisateur.get().getRole().name();

                    valide = authentication.getAuthorities()
                            .stream()
                            .anyMatch(
                                    a -> role.equals(a.getAuthority())
                            );
                }

                if (!valide) {
                    var session = request.getSession(false);

                    if (session != null) {
                        session.invalidate();
                    }

                    SecurityContextHolder.clearContext();

                    if (!PUBLIC_AUTH.contains(
                            request.getServletPath()
                    )) {
                        writeJson(
                                response, 401,
                                "{\"message\":\"Compte désactivé ou session à renouveler.\"}"
                        );
                        return;
                    }
                }
            }

            chain.doFilter(request, response);
        }
    }
}