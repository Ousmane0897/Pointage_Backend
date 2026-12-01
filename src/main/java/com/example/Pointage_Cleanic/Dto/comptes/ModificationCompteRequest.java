package com.example.Pointage_Cleanic.Dto.comptes;

import java.time.LocalDate;
import java.util.List;

/**
 * Modification des droits d'un compte (lot 1 / 1g) : profils, périmètre (sites ; vide = tous les
 * sites), date de fin d'un compte EXTERNE. {@code version} : verrou optimiste (409 si le compte a
 * changé entre-temps).
 */
public record ModificationCompteRequest(
        List<String> profilIds,
        List<String> siteIds,
        LocalDate dateExpiration,
        Long version) {
}
