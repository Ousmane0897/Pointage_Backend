package com.example.Pointage_Cleanic.Dto.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Droits du compte connecté ({@code GET /api/moi/droits}, lot 1 / 1g).
 *
 * @param droits            niveau par sous-rubrique (les sous-rubriques à AUCUN sont absentes), y
 *                          compris les sous-rubriques calculées des congés
 *                          ({@code rh.congesMesDemandes}, {@code rh.congesValidation})
 * @param inactiviteMinutes délai de déconnexion après inactivité ({@code securite.session.inactiviteMinutes})
 */
public record MoiDroitsDto(
        CompteMoi compte,
        Map<String, NiveauDroit> droits,
        Set<DroitSensible> sensibles,
        List<String> siteIds,
        long inactiviteMinutes,
        long dureeAccesMinutes) {

    public record CompteMoi(String id, String email, String prenom, String nom, String nomComplet,
                            TypeCompte type, String employeId, List<String> profils,
                            boolean mustChangePassword) {
    }
}
