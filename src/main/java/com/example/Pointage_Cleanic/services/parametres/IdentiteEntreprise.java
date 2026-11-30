package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Entreprise;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Identité de l'entreprise lue dans les paramètres {@code entreprise.*} (lot 1 / 1c, D16) : nom,
 * signature et pied de page des e-mails. Plus aucune de ces valeurs n'est écrite dans le code ;
 * une valeur vide fait disparaître la ligne correspondante. Lecture à la date du jour (date
 * d'envoi du message).
 */
@Component
@RequiredArgsConstructor
public class IdentiteEntreprise {

    private final ParametreService parametres;

    public String raisonSociale() {
        return texte(Entreprise.RAISON_SOCIALE);
    }

    public String nomApplication() {
        return texte(Entreprise.NOM_APPLICATION);
    }

    /**
     * Fin commune des e-mails HTML : « Cordialement », signature de l'équipe, puis pied de page
     * (accroche, ville, adresse du support, site web). Valeurs échappées.
     */
    public String finMailHtml() {
        StringBuilder html = new StringBuilder("""
                <p style="font-size:14px; color:#333;">Cordialement,</p>
                """);
        String signature = texte(Entreprise.SIGNATURE_EQUIPE);
        if (!signature.isEmpty()) {
            html.append("""
                    <p style="font-size:15px; font-weight:bold; color:#1B74E4;">
                    %s
                    </p>
                    """.formatted(echapper(signature)));
        }
        List<String> lignes = new ArrayList<>();
        ajouter(lignes, echapper(texte(Entreprise.PIED_DE_PAGE_MAIL)));
        ajouter(lignes, echapper(texte(Entreprise.VILLE)));
        String support = texte(Entreprise.EMAIL_SUPPORT);
        if (!support.isEmpty()) {
            lignes.add("📧 " + echapper(support));
        }
        String site = texte(Entreprise.SITE_WEB);
        if (!site.isEmpty()) {
            lignes.add("🌐 " + lienSite(site));
        }
        if (!lignes.isEmpty()) {
            html.append("""

                    <hr style="border:none; border-top:1px solid #ddd; margin-top:30px;">

                    <p style="font-size:12px; color:#777; text-align:center;">
                    %s
                    </p>
                    """.formatted(String.join("<br>\n", lignes)));
        }
        return html.toString();
    }

    private String texte(String cle) {
        String v = parametres.texteA(cle, parametres.aujourdhui());
        return v == null ? "" : v.strip();
    }

    private static void ajouter(List<String> lignes, String v) {
        if (!v.isEmpty()) {
            lignes.add(v);
        }
    }

    /** Lien cliquable pour une adresse http(s) seulement ; libellé sans le schéma. */
    private static String lienSite(String site) {
        if (!site.matches("(?i)https?://[^\s\"'<>]+")) {
            return echapper(site);
        }
        String libelle = site.replaceFirst("(?i)^https?://", "").replaceFirst("/$", "");
        return "<a href=\"%s\" style=\"color:#1B74E4;\">%s</a>".formatted(echapper(site), echapper(libelle));
    }

    /** Échappement HTML (caractères spéciaux seulement, accents conservés). */
    public static String echapper(String v) {
        return v == null ? "" : HtmlUtils.htmlEscape(v, "UTF-8");
    }
}
