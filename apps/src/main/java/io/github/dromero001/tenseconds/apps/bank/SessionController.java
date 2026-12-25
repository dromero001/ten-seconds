package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.bank.People.Role;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/session")
class SessionController {

    record SignIn(String username, String password) {
    }

    record Who(String name, Role role) {
    }

    /** @param token goes back in the header {@code X-CSRF-TOKEN} of everything that changes something */
    record Session(String token, Who who) {
    }

    record Problem(String why) {
    }

    private final AuthenticationManager authentication;
    private final SecurityContextRepository sessions;
    private final CsrfAuthenticationStrategy newToken;
    private final SignInAttempts attempts;
    private final SignIns signIns;
    private final People people;

    SessionController(AuthenticationManager authentication, SecurityContextRepository sessions, CsrfTokenRepository csrf,
                      SignInAttempts attempts, SignIns signIns, People people) {
        this.authentication = authentication;
        this.sessions = sessions;
        this.newToken = new CsrfAuthenticationStrategy(csrf);
        this.attempts = attempts;
        this.signIns = signIns;
        this.people = people;
    }

    @GetMapping
    Session session(CsrfToken token, Principal principal) {
        Who who = principal == null ? null : people.find(principal.getName()).map(p -> new Who(p.name(), p.role())).orElse(null);
        return new Session(token.getToken(), who);
    }

    /** Afterwards the page asks for the session again: the token has changed. */
    @PostMapping
    ResponseEntity<Problem> signIn(@RequestBody SignIn wanted, HttpServletRequest request, HttpServletResponse response) {
        String username = String.valueOf(wanted.username()).strip();
        if (attempts.closed(username)) {
            signIns.record(username, SignIns.Outcome.DOOR_CLOSED);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(new Problem("TOO_MANY_ATTEMPTS"));
        }
        Authentication who;
        try {
            who = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, String.valueOf(wanted.password())));
        } catch (AuthenticationException e) {
            attempts.failed(username);
            signIns.record(username, SignIns.Outcome.WRONG_PASSWORD);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Problem("WRONG_PASSWORD"));
        }
        attempts.succeeded(username);
        signIns.record(username, SignIns.Outcome.SIGNED_IN);
        request.getSession();
        request.changeSessionId(); // whoever knew the old one is left outside
        newToken.onAuthentication(who, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(who);
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, request, response);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void signOut(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
