package com.template.batch.listener.history;

import lombok.Builder;
import lombok.Value;

/**
 * Job 종료 시 BATCH_HISTORY 에 기록할 건수·파일 크기·결과 메시지.
 */
@Value
@Builder
public class BatchHistorySummary {
  int totalCount;
  int processCount;
  int unprocessCount;
  int fileSize;
  String resultMessage;
}
