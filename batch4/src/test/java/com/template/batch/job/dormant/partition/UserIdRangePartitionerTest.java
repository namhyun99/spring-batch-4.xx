package com.template.batch.job.dormant.partition;

import org.junit.jupiter.api.Test;
import org.springframework.batch.item.ExecutionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FROM_USER_ID;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.TO_USER_ID;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 범위 분할 규칙: 파티션 수는 항상 gridSize, 경계는 i*n/g 번째 USER_ID, 반열린 구간.
 */
class UserIdRangePartitionerTest {

  private final AtomicInteger countCalls = new AtomicInteger();
  private final AtomicInteger idAtCalls = new AtomicInteger();

  @Test
  void partition_20targets_grid4() {
    Map<String, ExecutionContext> result = partitioner(ids(20)).partition(4);

    assertThat(result).containsOnlyKeys("partition0", "partition1", "partition2", "partition3");
    assertRange(result, "partition0", null, "U06");
    assertRange(result, "partition1", "U06", "U11");
    assertRange(result, "partition2", "U11", "U16");
    assertRange(result, "partition3", "U16", null);
  }

  @Test
  void partition_unevenSplit() {
    Map<String, ExecutionContext> result = partitioner(ids(10)).partition(3);

    // 경계 offset 3, 6 (정수 나눗셈 10*1/3, 10*2/3)
    assertRange(result, "partition0", null, "U04");
    assertRange(result, "partition1", "U04", "U07");
    assertRange(result, "partition2", "U07", null);
  }

  @Test
  void partition_fewerTargetsThanGrid_emptyRanges() {
    Map<String, ExecutionContext> result = partitioner(ids(2)).partition(4);

    // 경계 offset 0, 1, 1 → 같은 경계가 겹친 파티션은 빈 범위
    assertThat(result).hasSize(4);
    assertRange(result, "partition0", null, "U01");
    assertRange(result, "partition1", "U01", "U02");
    assertRange(result, "partition2", "U02", "U02");
    assertRange(result, "partition3", "U02", null);
  }

  @Test
  void partition_noTargets_allBoundariesEmpty() {
    Map<String, ExecutionContext> result = partitioner(ids(0)).partition(4);

    assertThat(result).hasSize(4);
    assertRange(result, "partition0", null, "");
    assertRange(result, "partition1", "", "");
    assertRange(result, "partition2", "", "");
    assertRange(result, "partition3", "", null);
    assertThat(idAtCalls).hasValue(0);
  }

  @Test
  void partition_gridSizeOne_singleUnbounded() {
    Map<String, ExecutionContext> result = partitioner(ids(20)).partition(1);

    assertThat(result).containsOnlyKeys("partition0");
    assertRange(result, "partition0", null, null);
    assertThat(idAtCalls).hasValue(0);
  }

  @Test
  void partitionNames_noQueries() {
    List<String> names = new ArrayList<>(partitioner(ids(20)).getPartitionNames(4));

    assertThat(names).containsExactlyInAnyOrder("partition0", "partition1", "partition2", "partition3");
    assertThat(countCalls).hasValue(0);
    assertThat(idAtCalls).hasValue(0);
  }

  private UserIdRangePartitioner partitioner(List<String> sortedIds) {
    return new UserIdRangePartitioner(
            () -> {
              countCalls.incrementAndGet();
              return sortedIds.size();
            },
            offset -> {
              idAtCalls.incrementAndGet();
              return offset < sortedIds.size() ? sortedIds.get((int) offset) : null;
            });
  }

  /** U01 ~ Unn (정렬된 상태) */
  private List<String> ids(int count) {
    List<String> ids = new ArrayList<>();
    for (int i = 1; i <= count; i++) {
      ids.add(String.format("U%02d", i));
    }
    return ids;
  }

  /** 경계가 null 이면 키 자체가 없어야 한다 */
  private void assertRange(Map<String, ExecutionContext> result, String name, String from, String to) {
    ExecutionContext ctx = result.get(name);
    assertThat(ctx).as(name).isNotNull();
    if (from == null) {
      assertThat(ctx.containsKey(FROM_USER_ID)).as(name + " from 없음").isFalse();
    } else {
      assertThat(ctx.getString(FROM_USER_ID)).as(name + " from").isEqualTo(from);
    }
    if (to == null) {
      assertThat(ctx.containsKey(TO_USER_ID)).as(name + " to 없음").isFalse();
    } else {
      assertThat(ctx.getString(TO_USER_ID)).as(name + " to").isEqualTo(to);
    }
  }
}
