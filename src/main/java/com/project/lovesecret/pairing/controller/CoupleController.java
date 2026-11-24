package com.project.lovesecret.pairing.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.pairing.dto.CoupleResponse;
import com.project.lovesecret.pairing.service.CoupleService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The caller's couple. Without one: {@code 403 NOT_IN_COUPLE}. */
@RestController
@RequestMapping("/api/couples")
public class CoupleController {

    private final CoupleService service;

    public CoupleController(CoupleService service) {
        this.service = service;
    }

    @GetMapping("/current")
    public CoupleResponse current(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.current(me.id());
    }
}
