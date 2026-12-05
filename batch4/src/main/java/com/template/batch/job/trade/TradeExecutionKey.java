package com.template.batch.job.trade;

/**
 * 거래내역 Job 의 JobExecutionContext 키.
 */
public final class TradeExecutionKey {

  /** Job 파라미터: 거래일자 yyyy-MM-dd */
  public static final String TRADE_DATE = "tradeDate";

  /** D 건수 (추출: DB COUNT, 적재: 검증한 D 줄 수) */
  public static final String TOTAL_COUNT = "trade.totalCount";
  /** D 금액 합계 */
  public static final String TOTAL_SUM = "trade.totalSum";
  /** 만들어야 할 전체 파일 수 (추출) */
  public static final String TOTAL_FILES = "trade.totalFiles";
  /** 실제 파일 수 */
  public static final String FILE_COUNT = "trade.fileCount";
  /** 파일 바이트 합 */
  public static final String FILE_SIZE = "trade.fileSize";
  /** 처리할 파일 목록 "이름:크기,이름:크기" (적재) */
  public static final String FILE_LIST = "trade.fileList";

  private TradeExecutionKey() {
  }
}
