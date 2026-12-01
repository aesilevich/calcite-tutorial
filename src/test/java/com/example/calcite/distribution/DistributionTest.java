package com.example.calcite.distribution;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.calcite.physical.PhysicalConvention;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Tests for Distribution. */
class DistributionTest {
  /** List of all distributions */
  private static final List<Distribution> DISTRIBUTIONS = List.of(
      Distribution.REPLICATED,
      Distribution.RANDOM,
      Distribution.hash(List.of(0)),
      Distribution.hash(List.of(1)),
      Distribution.hash(List.of(0, 1)),
      Distribution.hash(List.of(1, 0)),
      Distribution.SINGLETON,
      Distribution.UNKNOWN);

  /** Checks that distribution satisfies only specified distributions */
  private static void assertSatisfies(Distribution distribution, Distribution... satisfied) {
    Set<Distribution> satisfiedSet = Set.of(satisfied);
    for (Distribution required : DISTRIBUTIONS) {
      assertThat(distribution + " satisfies " + required, distribution.satisfies(required),
          is(satisfiedSet.contains(required)));
    }
  }

  /** Tests distributions satisfied by REPLICATED distribution */
  @Test void testReplicatedSatisfies() {
    assertSatisfies(Distribution.REPLICATED, Distribution.REPLICATED, Distribution.SINGLETON,
        Distribution.UNKNOWN);
  }

  /** Tests distributions satisfied by RANDOM distribution */
  @Test void testRandomSatisfies() {
    assertSatisfies(Distribution.RANDOM, Distribution.RANDOM, Distribution.UNKNOWN);
  }

  /** Tests distributions satisfied by HASH_SHARDED distribution */
  @Test void testHashShardedSatisfies() {
    assertSatisfies(Distribution.hash(List.of(0)), Distribution.hash(List.of(0)),
        Distribution.RANDOM, Distribution.UNKNOWN);
  }

  /** Tests distributions satisfied by HASH_SHARDED distribution with multiple keys */
  @Test void testHashShardedWithMultipleKeysSatisfies() {
    assertSatisfies(Distribution.hash(List.of(0, 1)), Distribution.hash(List.of(0, 1)),
        Distribution.RANDOM, Distribution.UNKNOWN);
  }

  /** Tests that HASH_SHARDED distributions with same keys are same instance */
  @Test void testHashShardedCanonical() {
    assertThat(Distribution.hash(List.of(0, 1)) == Distribution.hash(List.of(0, 1)), is(true));
  }

  /** Tests printing HASH_SHARDED distribution with keys */
  @Test void testHashShardedToString() {
    assertThat(Distribution.hash(List.of(2, 0)).toString(), is("HASH_SHARDED[2, 0]"));
  }

  /** Tests error for HASH_SHARDED distribution without keys */
  @Test void testHashShardedWithoutKeys() {
    IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
        () -> Distribution.hash(List.of()));
    assertThat(e.getMessage(), is("Hash sharded distribution requires keys"));
  }

  /** Tests projection of HASH_SHARDED distribution that changes order of key columns */
  @Test void testProject() {
    assertThat(Distribution.hash(List.of(0, 1)).project(List.of(-1, 1, 0)),
        is(Distribution.hash(List.of(2, 1))));
  }

  /** Tests projection of HASH_SHARDED distribution that drops key column */
  @Test void testProjectWithDroppedKey() {
    assertThat(Distribution.hash(List.of(0, 1)).project(List.of(1, -1)),
        is(Distribution.RANDOM));
  }

  /** Tests that projection doesn't change distribution without keys */
  @Test void testProjectWithoutKeys() {
    assertThat(Distribution.REPLICATED.project(List.of(-1)), is(Distribution.REPLICATED));
  }

  /** Tests distributions satisfied by SINGLETON distribution */
  @Test void testSingletonSatisfies() {
    assertSatisfies(Distribution.SINGLETON, Distribution.SINGLETON, Distribution.UNKNOWN);
  }

  /** Tests distributions satisfied by UNKNOWN distribution */
  @Test void testUnknownSatisfies() {
    assertSatisfies(Distribution.UNKNOWN, Distribution.UNKNOWN);
  }

  /** Tests that distribution trait doesn't satisfy trait of other trait definition */
  @Test void testNotSatisfiesConvention() {
    assertThat(Distribution.SINGLETON.satisfies(PhysicalConvention.INSTANCE), is(false));
  }

  /** Tests that default distribution is SINGLETON */
  @Test void testDefault() {
    assertThat(DistributionTraitDef.INSTANCE.getDefault(), is(Distribution.SINGLETON));
  }
}
