package com.template.batch.job.dormant.partition;

import org.springframework.batch.core.partition.support.Partitioner;
import org.springframework.batch.item.ExecutionContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FROM_USER_ID;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.PARTITION_PREFIX;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.TO_USER_ID;

/**
 * 문자열 키(USER_ID)를 정렬 순서 기준으로 gridSize 개의 반열린 범위로 나눈다.
 * <pre>
 * partition0     : USER_ID &lt; b1
 * partition(i)   : b(i) &lt;= USER_ID &lt; b(i+1)
 * partition(g-1) : b(g-1) &lt;= USER_ID
 * </pre>
 * - 경계 b(i) 는 정렬된 대상의 i*n/g 번째 값이다. 범위가 틈 없이 이어져 분할 이후 생긴 대상도 누락되지 않는다.
 * - 파티션 수는 대상 건수와 무관하게 항상 gridSize 다. 대상이 적으면 일부 파티션이 빈 범위가 된다.
 * - 재시작 때 Spring Batch 는 partition() 을 다시 부르지만, 이름이 gridSize 로만 정해지므로 첫 실행과 같다.
 *   이전 실행이 있는 파티션은 그때 저장된 범위로 덮어써 실패한 것만 다시 실행된다.
 *   PartitionNameProvider 는 일부러 구현하지 않는다: 범위 계산 중 실패한 뒤 재시작하면 저장된 범위가 없어
 *   모든 워커가 범위 없이(전체 대상을) 실행되기 때문이다.
 * 대상 조건은 두 함수(건수, n번째 키)로만 받아 어떤 테이블에도 쓸 수 있다.
 */
public class UserIdRangePartitioner implements Partitioner {

  /** 대상이 0건일 때 경계: 마지막 파티션만 전체 범위("" 이상), 나머지는 빈 범위 */
  private static final String EMPTY_BOUNDARY = "";

  private final LongSupplier counter;
  private final LongFunction<String> idAtOffset;

  public UserIdRangePartitioner(LongSupplier counter, LongFunction<String> idAtOffset) {
    this.counter = counter;
    this.idAtOffset = idAtOffset;
  }

  @Override
  public Map<String, ExecutionContext> partition(int gridSize) {
    List<String> boundaries = boundaries(gridSize);

    Map<String, ExecutionContext> result = new HashMap<>();
    for (int i = 0; i < gridSize; i++) {
      ExecutionContext context = new ExecutionContext();
      // 첫 파티션은 하한, 마지막 파티션은 상한이 없다
      if (i > 0) {
        context.putString(FROM_USER_ID, boundaries.get(i - 1));
      }
      if (i < gridSize - 1) {
        context.putString(TO_USER_ID, boundaries.get(i));
      }
      result.put(name(i), context);
    }
    return result;
  }

  /**
   * 경계값 b1 .. b(g-1).
   * 건수와 경계값은 서로 다른 쿼리라 그 사이에 대상이 바뀔 수 있다. 경계가 없거나(null) 앞 경계보다 작아지면
   * 앞 경계로 보정해 항상 오름차순을 지킨다. 그래야 범위가 겹치지 않고(빈 범위는 생겨도 됨) 마지막 파티션이 나머지를 맡는다.
   */
  private List<String> boundaries(int gridSize) {
    List<String> boundaries = new ArrayList<>();
    if (gridSize <= 1) {
      return boundaries;
    }
    long count = counter.getAsLong();
    String previous = EMPTY_BOUNDARY;
    for (int i = 1; i < gridSize; i++) {
      String boundary = count == 0 ? EMPTY_BOUNDARY : idAtOffset.apply(i * count / gridSize);
      if (boundary == null || boundary.compareTo(previous) < 0) {
        boundary = previous;
      }
      boundaries.add(boundary);
      previous = boundary;
    }
    return boundaries;
  }

  private static String name(int index) {
    return PARTITION_PREFIX + index;
  }
}
