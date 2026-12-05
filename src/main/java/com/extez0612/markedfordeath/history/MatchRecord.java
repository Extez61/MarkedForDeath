package com.extez0612.markedfordeath.history;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Bitmiş bir maçın kaydı (history.yml'de saklanır). */
public final class MatchRecord {

    public enum Result {
        /** Runner görevi doğru şekilde tamamladı. */
        RUNNER_TASK(true),
        /** Bir koruyucu runner'ı öldürdü (runner + imposter kazanır). */
        GUARDIAN_KILL(true),
        /** Runner yanlış şekilde öldü. */
        WRONG_DEATH(false),
        /** Süre doldu. */
        TIME_UP(false),
        /** Runner oyundan çıktı. */
        RUNNER_LEFT(false),
        /** Bir yönetici /mfd stop ile durdurdu. */
        STOPPED(false);

        public final boolean runnerWon;

        Result(boolean runnerWon) { this.runnerWon = runnerWon; }

        public static Result parse(String s) {
            try {
                return valueOf(s);
            } catch (Exception e) {
                return STOPPED;
            }
        }
    }

    /** Oyuncu kimliği + maç anındaki adı. */
    public static final class PlayerRef {
        public final UUID uuid;
        public final String name;

        public PlayerRef(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name != null ? name : "?";
        }
    }

    public final int id;
    public final long startMillis;
    public final long endMillis;
    public final PlayerRef runner;
    /** 2 kişilik modda null. */
    public final PlayerRef imposter;
    public final List<PlayerRef> guardians;
    public final String taskKey;
    public final Result result;

    public MatchRecord(int id, long startMillis, long endMillis, PlayerRef runner, PlayerRef imposter,
                       List<PlayerRef> guardians, String taskKey, Result result) {
        this.id = id;
        this.startMillis = startMillis;
        this.endMillis = endMillis;
        this.runner = runner;
        this.imposter = imposter;
        this.guardians = Collections.unmodifiableList(new ArrayList<>(guardians));
        this.taskKey = taskKey;
        this.result = result;
    }

    public long durationSeconds() {
        return Math.max(0, (endMillis - startMillis) / 1000);
    }
}
