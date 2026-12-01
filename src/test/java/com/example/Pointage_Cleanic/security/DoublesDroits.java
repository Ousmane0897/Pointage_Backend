package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Optional;

/**
 * Doublures neutres des composants de droits (lot 1 / 1g) pour les tests unitaires de service :
 * aucun utilisateur connecté, donc rien n'est masqué ni protégé, et le périmètre est « tous les
 * sites ». Les règles elles-mêmes sont vérifiées par les tests d'intégration de sécurité.
 */
public final class DoublesDroits {

    private DoublesDroits() {
    }

    @SuppressWarnings("unchecked")
    public static ProtectionChampsSensibles protectionNeutre() {
        return new ProtectionChampsSensibles(Mockito.mock(ObjectProvider.class));
    }

    public static FiltrePerimetre perimetreNeutre() {
        FiltrePerimetre f = Mockito.mock(FiltrePerimetre.class);
        Mockito.lenient().when(f.critereEmployes()).thenReturn(Optional.empty());
        Mockito.lenient().when(f.critereSites()).thenReturn(Optional.empty());
        Mockito.lenient().when(f.employeVisible(Mockito.any())).thenReturn(true);
        Mockito.lenient().when(f.siteVisible(Mockito.any())).thenReturn(true);
        return f;
    }
}
