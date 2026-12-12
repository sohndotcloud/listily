package com.listily.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** In the packaged app the React build is served from /static; client-side routes fall back to index.html. */
@Controller
public class SpaController {

    @GetMapping({"/", "/login", "/forgot", "/invite/{token}", "/reset/{token}", "/account", "/groups", "/shopping", "/secret-santa", "/lists/{id}"})
    public String index() {
        return "forward:/index.html";
    }
}
