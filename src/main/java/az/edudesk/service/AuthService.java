package az.edudesk.service;

import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.PasswordHasher;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

/**
 * Authentication and user registration service backed by {@link UserRepository}.
 */
public final class AuthService {

    private final UserRepository userRepository;
    private final SessionManager sessionManager;

    public AuthService(UserRepository userRepository, SessionManager sessionManager) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    /**
     * Authenticates an active user by email and password and opens a desktop session on success.
     */
    public Optional<User> login(String email, String rawPassword) throws SQLException {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return Optional.empty();
        }
        Optional<User> found = userRepository.findByEmail(email.trim());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        User user = found.get();
        if (!user.active() || !PasswordHasher.verify(rawPassword, user.passwordHash())) {
            return Optional.empty();
        }
        sessionManager.startSession(user);
        return Optional.of(user);
    }

    /**
     * Registers a new user with a securely hashed password, rejecting duplicate emails.
     */
    public User register(long branchId, String fullName, String email, String phone, String rawPassword, Role role)
            throws SQLException {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email must not be blank");
        }
        if (userRepository.findByEmail(email.trim()).isPresent()) {
            throw new IllegalStateException("Email already registered: " + email.trim());
        }
        String hash = PasswordHasher.hash(rawPassword);
        User toSave = new User(0L, branchId, fullName, email.trim().toLowerCase(), phone, hash, role, true);
        return userRepository.save(toSave);
    }

    public void logout() {
        sessionManager.clearSession();
    }
}
