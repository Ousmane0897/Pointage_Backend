package com.example.Pointage_Cleanic.controllers.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.services.comptes.JournalAcces;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Paramètres et accès › Journal des accès (lot 1 / 1g, D6, CDC §13.1) : lecture seule, filtrable
 * et paginée. Droit {@code parametres.journaux} en lecture. Aucune route d'écriture.
 */
@Tag(name = "journal-acces")
@RestController
@RequestMapping("/api/parametres/journal-acces")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('parametres.journaux', 'LECTURE')")
public class JournalAccesController {

    private final JournalAcces journal;

    @GetMapping
    public PageResponse<EntreeAcces> rechercher(
            @RequestParam(required = false) String compteId,
            @RequestParam(required = false) TypeEvenementAcces type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant au,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        Page<EntreeAcces> p = journal.rechercher(compteId, type, du, au,
                PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 200)));
        return PageResponse.of(p.getContent(), p.getTotalElements());
    }
}
