package com.laborator.authservice.service;

import com.laborator.authservice.dto.AuthResponse;
import com.laborator.authservice.dto.LoginRequest;
import com.laborator.authservice.dto.RegisterRequest;
import com.laborator.authservice.dto.UserResponse;
import com.laborator.authservice.exception.ApiException;
import com.laborator.authservice.model.Role;
import com.laborator.authservice.model.UserAccount;
import com.laborator.authservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    private final UUID userId = UUID.randomUUID();

    @Test
    void registerStoresNormalizedUser() {
        when(userRepository.existsByEmailIgnoreCase("ion@student.ro")).thenReturn(false);
        when(userRepository.existsByUsernameIgnoreCase("ion.popescu")).thenReturn(false);
        when(passwordEncoder.encode("parola123")).thenReturn("$2a$10$hash");
        when(userRepository.save(any(UserAccount.class))).thenAnswer(invocation -> {
            UserAccount user = invocation.getArgument(0);
            user.setId(userId);
            return user;
        });

        UserResponse response = authService.register(new RegisterRequest(
                "  Ion@Student.RO ", "ion.popescu", "Ion Popescu", "parola123"));

        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userRepository).save(captor.capture());
        UserAccount saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("ion@student.ro");
        assertThat(saved.getUsername()).isEqualTo("ion.popescu");
        assertThat(saved.getPasswordHash()).isEqualTo("$2a$10$hash");
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.isEnabled()).isTrue();
        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.email()).isEqualTo("ion@student.ro");
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("ion@student.ro")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest(
                "ion@student.ro", "ion.popescu", "Ion Popescu", "parola123")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("email")
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void registerRejectsDuplicateUsername() {
        when(userRepository.existsByEmailIgnoreCase("ion@student.ro")).thenReturn(false);
        when(userRepository.existsByUsernameIgnoreCase("ion.popescu")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest(
                "ion@student.ro", "ion.popescu", "Ion Popescu", "parola123")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Username");
    }

    @Test
    void loginReturnsTokenForValidCredentials() {
        UserAccount user = existingUser();
        when(userRepository.findByEmailIgnoreCase("ion@student.ro")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("parola123", "$2a$10$hash")).thenReturn(true);
        when(jwtService.issue(user)).thenReturn(new JwtService.IssuedToken("jwt-token", 3600));

        AuthResponse response = authService.login(new LoginRequest("ION@student.ro", "parola123"));

        assertThat(response.accessToken()).isEqualTo("jwt-token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600);
        assertThat(response.user().id()).isEqualTo(userId);
    }

    @Test
    void loginRejectsWrongPassword() {
        UserAccount user = existingUser();
        when(userRepository.findByEmailIgnoreCase("ion@student.ro")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("gresit", "$2a$10$hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("ion@student.ro", "gresit")))
                .isInstanceOf(ApiException.class)
                .hasMessage("Email sau parolă greșită.");
    }

    @Test
    void loginRejectsUnknownEmail() {
        when(userRepository.findByEmailIgnoreCase("nimeni@student.ro")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nimeni@student.ro", "parola123")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void loginRejectsDisabledAccount() {
        UserAccount user = existingUser();
        user.setEnabled(false);
        when(userRepository.findByEmailIgnoreCase("ion@student.ro")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("parola123", "$2a$10$hash")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("ion@student.ro", "parola123")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void getByIdReturnsExistingUser() {
        when(userRepository.findById(userId)).thenReturn(Optional.of(existingUser()));

        UserResponse response = authService.getById(userId);

        assertThat(response.username()).isEqualTo("ion.popescu");
    }

    @Test
    void getByIdThrowsWhenMissing() {
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.getById(userId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private UserAccount existingUser() {
        UserAccount user = new UserAccount();
        user.setId(userId);
        user.setEmail("ion@student.ro");
        user.setUsername("ion.popescu");
        user.setDisplayName("Ion Popescu");
        user.setPasswordHash("$2a$10$hash");
        user.setRole(Role.USER);
        user.setEnabled(true);
        return user;
    }
}
