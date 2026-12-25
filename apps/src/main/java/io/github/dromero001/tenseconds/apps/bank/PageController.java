package io.github.dromero001.tenseconds.apps.bank;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/** The web application, whichever of its pages is asked for, and what it needs to know before anybody signs in. */
@Controller
class PageController {

    /** The invented people of the demonstration, both banks', so that whoever tries it can come in and has somebody to pay. */
    record About(String bic, String password, List<DemoUser> users, List<Example> examples) {
    }

    record DemoUser(String username, String name, People.Role role) {
    }

    record Example(String iban, String holder) {
    }

    private final BankApplication.Settings settings;

    PageController(BankApplication.Settings settings) {
        this.settings = settings;
    }

    @GetMapping({"/sign-in", "/accounts", "/pay", "/history", "/operations"})
    String application() {
        return "forward:/index.html";
    }

    @GetMapping("/api/bank")
    @ResponseBody
    About about() {
        boolean demo = settings.demoData();
        return new About(settings.id().code(), demo ? DemoData.PASSWORD : null,
                demo ? DemoData.usersOf(settings.entity()) : List.of(),
                demo ? DemoData.all().stream().map(a -> new Example(a.iban().value(), a.holders().getFirst().name())).toList() : List.of());
    }
}
