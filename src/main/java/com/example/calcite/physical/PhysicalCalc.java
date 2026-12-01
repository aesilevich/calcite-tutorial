package com.example.calcite.physical;

import java.util.List;

import org.apache.calcite.plan.RelOptCluster;
import org.apache.calcite.plan.RelTraitSet;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.RelWriter;
import org.apache.calcite.rel.core.Calc;
import org.apache.calcite.rel.hint.RelHint;
import org.apache.calcite.rex.RexProgram;
import org.apache.calcite.util.Pair;

import com.example.calcite.distribution.Distribution;
import com.example.calcite.distribution.DistributionTraitDef;

import static java.util.Objects.requireNonNull;

/** Physical calc node. */
public class PhysicalCalc extends Calc implements PhysicalNode {
  public PhysicalCalc(RelOptCluster cluster, RelTraitSet traitSet, List<RelHint> hints,
      RelNode input, RexProgram program) {
    super(cluster, traitSet, hints, input, program);
  }

  @Override public Calc copy(RelTraitSet traitSet, RelNode input, RexProgram program) {
    return new PhysicalCalc(getCluster(), traitSet, getHints(), input, program);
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
    List<Integer> inputIndexes =
        PhysicalProject.inputIndexes(program.expandList(program.getProjectList()));
    return traitsWithDistribution(inputDistribution.project(inputIndexes), inputDistribution);
  }

  @Override public RelWriter explainTerms(RelWriter pw) {
    return explainDistribution(super.explainTerms(pw));
  }
}
