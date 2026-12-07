package com.example.calcite.distribution;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.apache.calcite.plan.RelOptPlanner;
import org.apache.calcite.plan.RelTrait;
import org.apache.calcite.util.ImmutableIntList;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Trait that describes location of data in distributed system. */
public final class Distribution implements RelTrait {
  /** Type of distribution. */
  public enum Type {
    /** Whole data set is available on each node. */
    REPLICATED,

    /** Data is split into disjoint parts, each node contains only subset of these parts. */
    RANDOM,

    /** Data is split into disjoint shards based on set of columns. */
    HASH_SHARDED,

    /** Whole data set is located on only one node. */
    SINGLETON,

    /** Distribution is not determined yet. */
    UNKNOWN
  }

  public static final Distribution REPLICATED = canonize(Type.REPLICATED, ImmutableIntList.of());
  public static final Distribution RANDOM = canonize(Type.RANDOM, ImmutableIntList.of());
  public static final Distribution SINGLETON = canonize(Type.SINGLETON, ImmutableIntList.of());
  public static final Distribution UNKNOWN = canonize(Type.UNKNOWN, ImmutableIntList.of());

  /** Type of distribution. */
  private final Type type;

  /** Indexes of key columns for hash sharded distribution, empty for other distributions. */
  private final ImmutableIntList keys;

  private Distribution(Type type, ImmutableIntList keys) {
    this.type = type;
    this.keys = keys;
  }

  /** Returns canonical instance of distribution with specified type and keys. */
  private static Distribution canonize(Type type, ImmutableIntList keys) {
    return DistributionTraitDef.INSTANCE.canonize(new Distribution(type, keys));
  }

  /** Returns hash sharded distribution with specified indexes of key columns. */
  public static Distribution hash(List<Integer> keys) {
    if (keys.isEmpty()) {
      throw new IllegalArgumentException("Hash sharded distribution requires keys");
    }

    return canonize(Type.HASH_SHARDED, ImmutableIntList.copyOf(keys));
  }

  /** Returns type of distribution. */
  public Type getType() {
    return type;
  }

  /** Returns indexes of key columns, empty list for distributions other than hash sharded. */
  public ImmutableIntList getKeys() {
    return keys;
  }

  /**
   * Returns distribution of projection output for input with this distribution. Each
   * element of input indexes is index of input column for corresponding output column, or
   * -1 if output column is not input column. Returns RANDOM if some key column is not in
   * output.
   */
  public Distribution project(List<Integer> inputIndexes) {
    if (keys.isEmpty()) {
      return this;
    }

    List<Integer> outputKeys = new ArrayList<>();
    for (int key : keys) {
      int outputKey = inputIndexes.indexOf(key);
      if (outputKey < 0) {
        return RANDOM;
      }
      outputKeys.add(outputKey);
    }

    return hash(outputKeys);
  }

  /** Returns definition of distribution trait. */
  @Override public DistributionTraitDef getTraitDef() {
    return DistributionTraitDef.INSTANCE;
  }

  /**
   * Returns whether this distribution satisfies specified distribution. Any distribution
   * satisfies UNKNOWN, hash sharded distribution satisfies RANDOM, replicated distribution
   * satisfies SINGLETON, other distributions
   * satisfy only themselves. Hash sharded distributions satisfy each other only with same
   * keys.
   */
  @Override public boolean satisfies(RelTrait trait) {
    if (!(trait instanceof Distribution required)) {
      return false;
    }

    switch (required.type) {
    case UNKNOWN:
      return true;

    case RANDOM:
      return type == Type.RANDOM || type == Type.HASH_SHARDED;

    case SINGLETON:
      return type == Type.SINGLETON || type == Type.REPLICATED;

    default:
      return equals(required);
    }
  }

  @Override public void register(RelOptPlanner planner) {}

  @Override public boolean equals(@Nullable Object o) {
    return this == o
        || o instanceof Distribution that && type == that.type && keys.equals(that.keys);
  }

  @Override public int hashCode() {
    return Objects.hash(type, keys);
  }

  @Override public String toString() {
    return keys.isEmpty() ? type.toString() : type.toString() + keys;
  }
}
