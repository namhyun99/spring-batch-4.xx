package com.template.batch.job.trade.file;

/**
 * 파일의 한 줄(H/D/F 레코드). 검증 오류 위치를 남기려고 파일 안 줄번호를 함께 갖는다.
 */
public interface TradeRecord {

  int getLineNumber();

  void setLineNumber(int lineNumber);
}
