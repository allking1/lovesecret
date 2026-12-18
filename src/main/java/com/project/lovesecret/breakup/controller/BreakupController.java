package com.project.lovesecret.breakup.controller;

import com.project.lovesecret.breakup.dto.CoupleStatusResponse;
import com.project.lovesecret.breakup.service.BreakupService;
import com.project.lovesecret.common.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** "Chia tay" and "Khôi phục" of the caller's couple (SPEC 5.7 BR-BR-1…3). */
@RestController
@RequestMapping("/api/couples/current")
public class BreakupController {

    private final BreakupService service;

    public BreakupController(BreakupService service) {
        this.service = service;
    }

    @PostMapping("/breakup")
    public CoupleStatusResponse breakup(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.pause(me.id());
    }

    @PostMapping("/restore")
    public CoupleStatusResponse restore(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.restore(me.id());
    }
}
