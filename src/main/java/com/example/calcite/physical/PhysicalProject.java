package com.example.calcite.physical;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.apache.calcite.plan.RelOptCluster;
import org.apache.calcite.plan.RelTraitSet;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.RelWriter;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.hint.RelHint;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rex.RexInputRef;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.util.Pair;

import com.example.calcite.distribution.Distribution;
import com.example.calcite.distribution.DistributionTraitDef;

import static java.util.Objects.requireNonNull;

/** Physical node for projection. */
public class PhysicalProject extends Project implements PhysicalNode {
  public PhysicalProject(RelOptCluster cluster, RelTraitSet traitSet, List<RelHint> hints,
      RelNode input, List<? extends RexNode> projects, RelDataType rowType) {
    super(cluster, traitSet, hints, input, projects, rowType, Set.of());
  }

  @Override public Project copy(RelTraitSet traitSet, RelNode input, List<RexNode> projects,
      RelDataType rowType) {
    return new PhysicalProject(getCluster(), traitSet, getHints(), input, projects, rowType);
  }

  @Override public Pair<RelTraitSet, List<RelTraitSet>> passThroughTraits(
      RelTraitSet required) {
    Distribution distribution = required.getTrait(DistributionTraitDef.INSTANCE);
    return traitsWithDistribution(distribution, distribution);
  }

  @Override public Pair<RelTraitSet, List<RelTraitSet>> deriveTraits(RelTraitSet childTraits,
      int childId) {
    Distribution inputDistribution =
        requireNonNull(childTraits.getTrait(DistributionTraitDef.INSTANCE), "distribution");
    return traitsWithDistribution(inputDistribution.project(inputIndexes(getProjects())),
        inputDistribution);
  }

  /**
   * Returns index of input column for each of specified expressions, or -1 if expression
   * is not reference to input column.
   */
  public static List<Integer> inputIndexes(List<RexNode> projects) {
    List<Integer> indexes = new ArrayList<>();
    for (RexNode project : projects) {
      indexes.add(project instanceof RexInputRef ref ? ref.getIndex() : -1);
    }
    return indexes;
  }

  @Override public RelWriter explainTerms(RelWriter pw) {
    return explainDistribution(super.explainTerms(pw));
  }
}
