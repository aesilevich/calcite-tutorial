package com.example.calcite.physical;

import java.util.List;

import org.apache.calcite.plan.RelOptCluster;
import org.apache.calcite.plan.RelTraitSet;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.RelWriter;
import org.apache.calcite.rel.core.Filter;
import org.apache.calcite.rel.hint.RelHint;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.util.Pair;

import com.example.calcite.distribution.Distribution;
import com.example.calcite.distribution.DistributionTraitDef;

/** Physical node for filter */
public class PhysicalFilter extends Filter implements PhysicalNode {
  public PhysicalFilter(RelOptCluster cluster, RelTraitSet traitSet, List<RelHint> hints,
      RelNode input, RexNode condition) {
    super(cluster, traitSet, hints, input, condition);
  }

  @Override public Filter copy(RelTraitSet traitSet, RelNode input, RexNode condition) {
    return new PhysicalFilter(getCluster(), traitSet, getHints(), input, condition);
  }

  @Override public Pair<RelTraitSet, List<RelTraitSet>> passThroughTraits(
      RelTraitSet required) {
    Distribution distribution = required.getTrait(DistributionTraitDef.INSTANCE);
    return traitsWithDistribution(distribution, distribution);
  }

  @Override public Pair<RelTraitSet, List<RelTraitSet>> deriveTraits(RelTraitSet childTraits,
      int childId) {
    Distribution distribution = childTraits.getTrait(DistributionTraitDef.INSTANCE);
    return traitsWithDistribution(distribution, distribution);
  }

  @Override public RelWriter explainTerms(RelWriter pw) {
    return explainDistribution(super.explainTerms(pw));
  }
}
