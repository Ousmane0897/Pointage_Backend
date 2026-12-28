package com.example.Pointage_Cleanic.Enum.fichiers;

import java.util.Set;

/**
 * Catégorie d'un fichier (lot 1 / 1i, D12) et types admis au dépôt, reconnus par la signature du
 * contenu (décision du 22/12 : photo en JPEG, PNG ou WEBP ; pièces techniques et contrats en PDF ;
 * pièces justificatives en PDF ou en image). Un fichier déjà présent avant 1i hors de ces types est
 * conservé et signalé (cas {@code TYPE_NON_ADMIS} de la migration 0055, non bloquant).
 *
 * <p>{@code sensible} : chaque consultation est inscrite au journal des accès (D6 ; décision du
 * 22/12 : justificatif, documents RH, contrat de travail, pièces des sanctions).
 */
public enum CategorieFichier {
    PHOTO(Types.IMAGES, false),
    SIGNATURE(Set.of(Types.PNG, Types.JPEG), false),
    CONTRAT(Types.PDF_SEUL, true),
    DOCUMENT_RH(Types.PDF_ET_IMAGES, true),
    JUSTIFICATIF(Types.PDF_ET_IMAGES, true),
    PIECE_SANCTION(Types.PDF_ET_IMAGES, true),
    FDS(Types.PDF_SEUL, false),
    FICHE_TECHNIQUE(Types.PDF_SEUL, false),
    CAHIER_DES_CHARGES(Types.PDF_SEUL, false),
    AUTRE(Types.PDF_ET_IMAGES, false);

    private final Set<String> typesAdmis;
    private final boolean sensible;

    CategorieFichier(Set<String> typesAdmis, boolean sensible) {
        this.typesAdmis = typesAdmis;
        this.sensible = sensible;
    }

    public Set<String> typesAdmis() {
        return typesAdmis;
    }

    public boolean admet(String mimeType) {
        return mimeType != null && typesAdmis.contains(mimeType);
    }

    public boolean sensible() {
        return sensible;
    }

    /** Types MIME, tels que les nomme la détection par signature. */
    public static final class Types {
        public static final String PDF = "application/pdf";
        public static final String JPEG = "image/jpeg";
        public static final String PNG = "image/png";
        public static final String WEBP = "image/webp";
        static final Set<String> IMAGES = Set.of(JPEG, PNG, WEBP);
        static final Set<String> PDF_SEUL = Set.of(PDF);
        static final Set<String> PDF_ET_IMAGES = Set.of(PDF, JPEG, PNG, WEBP);

        private Types() {
        }
    }
}
