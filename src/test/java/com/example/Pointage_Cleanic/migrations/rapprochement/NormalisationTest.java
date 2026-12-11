package com.example.Pointage_Cleanic.migrations.rapprochement;

import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation.EtatTelephone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class NormalisationTest {

    @Test
    void texte_minuscules_sans_accents_ni_ponctuation() {
        assertThat(Normalisation.texte("  Ndèye-Fatou  DIÔP ")).isEqualTo("ndeye fatou diop");
        assertThat(Normalisation.texte("Agence  Plateau / Sacré-Cœur")).isEqualTo("agence plateau sacre coeur");
        assertThat(Normalisation.texte(null)).isEmpty();
    }

    @Test
    void email_minuscules_sans_espaces() {
        assertThat(Normalisation.email(" Awa.Ba @Exemple.SN ")).isEqualTo("awa.ba@exemple.sn");
        assertThat(Normalisation.email("sans-arobase")).isEmpty();
        assertThat(Normalisation.email(null)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "'77 123 45 67', +221771234567",
            "'771234567', +221771234567",
            "'+221 77 123 45 67', +221771234567",
            "'00221771234567', +221771234567",
            "'221-33-800-00-00', +221338000000",
    })
    void telephone_senegalais_normalise_en_e164(String brut, String attendu) {
        Normalisation.Telephone t = Normalisation.telephone(brut);
        assertThat(t.etat()).isEqualTo(EtatTelephone.NORMALISE);
        assertThat(t.valeur()).isEqualTo(attendu);
    }

    @ParameterizedTest
    @CsvSource({"'+33 6 12 34 56 78'", "'12345'", "'661234567'", "'77 12'"})
    void autre_format_non_normalisable(String brut) {
        Normalisation.Telephone t = Normalisation.telephone(brut);
        assertThat(t.etat()).isEqualTo(EtatTelephone.NON_NORMALISABLE);
        assertThat(t.valeur()).isNull();
    }

    @Test
    void telephone_vide() {
        assertThat(Normalisation.telephone("  ").etat()).isEqualTo(EtatTelephone.VIDE);
        assertThat(Normalisation.telephone(null).etat()).isEqualTo(EtatTelephone.VIDE);
    }

    @Test
    void noms_concordent_a_deux_fautes_pres_et_dans_les_deux_ordres() {
        assertThat(Normalisation.nomsConcordent("Diop", "Awa", "DIOP", "Awa")).isTrue();
        assertThat(Normalisation.nomsConcordent("Diop", "Awa", "Diouf", "Awa")).isTrue();   // 2 substitutions
        assertThat(Normalisation.nomsConcordent("Diop", "Awa", "Awa", "Diop")).isTrue();    // ordre inversé
        assertThat(Normalisation.nomsConcordent("Diop", "Awa", "Ndiaye", "Moussa")).isFalse();
        assertThat(Normalisation.nomsConcordent("", null, "", null)).isFalse();
    }

    @Test
    void levenshtein() {
        assertThat(Normalisation.levenshtein("kitten", "sitting")).isEqualTo(3);
        assertThat(Normalisation.levenshtein("", "abc")).isEqualTo(3);
        assertThat(Normalisation.levenshtein("abc", "abc")).isZero();
    }

    @Test
    void email_masque() {
        assertThat(Normalisation.masquerEmail("awa.ba@exemple.sn")).isEqualTo("a*****@exemple.sn");
        assertThat(Normalisation.masquerEmail("a@exemple.sn")).isEqualTo("***@exemple.sn");
        assertThat(Normalisation.masquerEmail(null)).isNull();
    }
}
