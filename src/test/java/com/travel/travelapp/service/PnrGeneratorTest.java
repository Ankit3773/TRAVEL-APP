package com.travel.travelapp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class PnrGeneratorTest {

    private final PnrGenerator generator = new PnrGenerator();

    @Test
    void pnrIsNtFollowedByEightCharactersFromTheAlphabet() {
        for (int i = 0; i < 1_000; i++) {
            assertThat(generator.next()).matches("^NT[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}$");
        }
    }

    @Test
    void pnrNeverContainsLookalikeCharacters() {
        for (int i = 0; i < 1_000; i++) {
            // The prefix "NT" has none of these either.
            assertThat(generator.next()).doesNotContain("0", "O", "1", "I");
        }
    }

    @Test
    void alphabetHasThirtyTwoDistinctCharacters() {
        Set<Character> distinct = new HashSet<>();
        for (char c : PnrGenerator.ALPHABET.toCharArray()) {
            distinct.add(c);
        }
        assertThat(distinct).hasSize(32).doesNotContain('0', 'O', '1', 'I');
    }

    @Test
    void consecutivePnrsDiffer() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            seen.add(generator.next());
        }
        // 10,000 draws from ~1.1 trillion values: a repeat would point to a broken random source.
        assertThat(seen).hasSize(10_000);
    }

    @Test
    void retriesWhenTheFirstCandidateIsTaken() {
        PnrGenerator fixed = new PnrGenerator(new SequenceRandom(0, 1));
        String first = "NT" + "A".repeat(8);  // index 0 on every draw
        String second = "NT" + "B".repeat(8); // index 1 on every draw
        List<String> checked = new ArrayList<>();

        String pnr = fixed.generateUnique(candidate -> {
            checked.add(candidate);
            return candidate.equals(first);
        });

        assertThat(pnr).isEqualTo(second);
        assertThat(checked).containsExactly(first, second);
    }

    @Test
    void givesUpAfterMaxAttempts() {
        int[] attempts = {0};
        assertThatThrownBy(() -> generator.generateUnique(candidate -> {
            attempts[0]++;
            return true;
        })).isInstanceOf(IllegalStateException.class);
        assertThat(attempts[0]).isEqualTo(PnrGenerator.MAX_ATTEMPTS);
    }

    /** Returns each value 8 times (one whole PNR), then the next value. */
    private static final class SequenceRandom implements RandomGenerator {
        private final int[] values;
        private int calls;

        SequenceRandom(int... values) {
            this.values = values;
        }

        @Override
        public int nextInt(int bound) {
            int value = values[Math.min(calls / PnrGenerator.RANDOM_LENGTH, values.length - 1)];
            calls++;
            return value;
        }

        @Override
        public long nextLong() {
            throw new UnsupportedOperationException();
        }
    }
}
