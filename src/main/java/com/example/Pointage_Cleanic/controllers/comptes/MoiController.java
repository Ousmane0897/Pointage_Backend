package com.example.Pointage_Cleanic.controllers.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.MoiDroitsDto;
import com.example.Pointage_Cleanic.services.comptes.MoiService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Espace du compte connecté (lot 1 / 1g, D9) : ses droits, lus par la barre latérale et
 * {@code module.guard.ts} du front. Le JWT ne porte plus aucun droit.
 */
@Tag(name = "moi")
@RestController
@RequestMapping("/api/moi")
@RequiredArgsConstructor
@PreAuthorize("@droits.connecte()")
public class MoiController {

    private final MoiService moiService;

    @GetMapping("/droits")
    public MoiDroitsDto droits() {
        return moiService.droits();
    }
}
