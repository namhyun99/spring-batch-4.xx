package com.template.batch.job.dormant.partition;

/**
 * 휴면 회원 처리 파티션 Job 의 이름·키·한도.
 */
public final class DormantPartitionKeys {

  public static final String JOB_NAME = "dormantUserPartitionJob";
  public static final String MOVE_STEP_NAME = "dormantPartitionMoveStep";
  public static final String MOVE_WORKER_STEP_NAME = "dormantPartitionMoveWorkerStep";
  public static final String FLAG_STEP_NAME = "dormantPartitionFlagStep";
  public static final String FLAG_WORKER_STEP_NAME = "dormantPartitionFlagWorkerStep";

  /** Job 파라미터 */
  public static final String GRID_SIZE = "gridSize";
  public static final String BASE_DATE = "baseDate";

  /** 워커 StepExecutionContext 의 범위 경계 (반열린 구간 [from, to)) */
  public static final String FROM_USER_ID = "fromUserId";
  public static final String TO_USER_ID = "toUserId";

  public static final int DEFAULT_GRID_SIZE = 4;
  /** 워커 하나가 읽기·쓰기 커넥션을 하나씩 쓰므로 Hikari 풀(20) 안에서 여유를 둔 상한 */
  public static final int MAX_GRID_SIZE = 8;

  /** 파티션 이름 접두어: partition0, partition1, ... */
  public static final String PARTITION_PREFIX = "partition";

  private DormantPartitionKeys() {
  }
}
