package com.template.batch.job.trade.file;

/**
 * 줄 형식 오류. 메시지는 그대로 검증 실패 사유(한국어)로 쓰인다.
 */
public class TradeFileFormatException extends RuntimeException {

  public TradeFileFormatException(String reason) {
    super(reason);
  }
}
