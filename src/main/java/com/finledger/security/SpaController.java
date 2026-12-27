package com.finledger.security;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the Angular app for client-side routes such as /payments/12 when the browser page is refreshed. */
@Controller
class SpaController {
    private static final String ROUTES = "login|register|dashboard|payments|ledger|reconciliation|reports|profile|admin";

    @GetMapping({"/{route:" + ROUTES + "}", "/{route:" + ROUTES + "}/**"})
    String forward() {
        return "forward:/index.html";
    }
}
