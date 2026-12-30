package com.example.Pointage_Cleanic.services.comptes;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite de débit des routes publiques du second facteur (lot 1 / 1k), par adresse IP, sur le
 * principe de {@code PointageLimiteurDebit} : fenêtre glissante d'une minute, en mémoire, par instance.
 * Le nombre d'essais par code et le verrouillage (D6) restent la vraie protection.
 */
@Component
public class LimiteurDeuxiemeFacteur {

    private static final Duration FENETRE = Duration.ofMinutes(1);

    private final int parIpParMinute;
    private final Clock clock;
    private final Map<String, Deque<Instant>> appels = new ConcurrentHashMap<>();

    public LimiteurDeuxiemeFacteur(@Value("${securite.double-authentification.limite.par-ip-par-minute:30}") int parIpParMinute,
                                   Clock clock) {
        this.parIpParMinute = parIpParMinute;
        this.clock = clock;
    }

    /** Vrai si l'appel est admis (et compté). */
    public boolean admettre(String ip) {
        String cle = ip == null ? "?" : ip;
        Instant maintenant = clock.instant();
        Deque<Instant> file = appels.computeIfAbsent(cle, k -> new ArrayDeque<>());
        synchronized (file) {
            while (!file.isEmpty() && file.peekFirst().isBefore(maintenant.minus(FENETRE))) {
                file.pollFirst();
            }
            if (file.size() >= parIpParMinute) {
                return false;
            }
            file.addLast(maintenant);
            return true;
        }
    }

    /** Tests : remise à zéro. */
    public void reinitialiser() {
        appels.clear();
    }
}
