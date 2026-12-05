package com.template.batch.job.trade.export;

/**
 * 추출 실패 (원천 데이터가 파일 형식에 맞지 않음, 파일 검증 실패).
 */
public class TradeExportException extends RuntimeException {

  public TradeExportException(String message) {
    super(message);
  }
}
