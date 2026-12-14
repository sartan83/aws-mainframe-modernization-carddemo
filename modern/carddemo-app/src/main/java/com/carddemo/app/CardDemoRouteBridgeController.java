package com.carddemo.app;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Bridges cross-module UI route aliases so menu navigation from {@code COMEN01}
 * resolves cleanly to all wired online modules.
 */
@Controller
public class CardDemoRouteBridgeController {

    @GetMapping("/ui/copaus0")
    public String redirectPendingAuthSummary() {
        return "redirect:/ui/copau00";
    }

    @GetMapping("/ui/copaus1")
    public String redirectPendingAuthDetail() {
        return "redirect:/ui/copau01";
    }
}
