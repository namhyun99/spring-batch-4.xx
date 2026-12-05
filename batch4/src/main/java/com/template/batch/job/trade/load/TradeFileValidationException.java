package com.template.batch.job.trade.load;

import lombok.Getter;

/**
 * 받은 파일 검증 실패. 원인 예외를 붙이지 않는다 — 이력에는 가장 안쪽 원인의 메시지가 남으므로
 * "{파일명}:{줄번호} {사유}" 가 그대로 남도록 이 예외 자신이 가장 안쪽이어야 한다.
 */
@Getter
public class TradeFileValidationException extends RuntimeException {

  /** 파일과 무관한 오류(파일 없음, 순번 누락 등)의 파일명 자리 */
  public static final String NO_FILE = "-";

  private final String fileName;
  private final int lineNumber;
  private final String reason;

  public TradeFileValidationException(String fileName, int lineNumber, String reason) {
    super(NO_FILE.equals(fileName) ? reason : fileName + ":" + lineNumber + " " + reason);
    this.fileName = fileName;
    this.lineNumber = lineNumber;
    this.reason = reason;
  }

  public static TradeFileValidationException of(String reason) {
    return new TradeFileValidationException(NO_FILE, 0, reason);
  }
}
