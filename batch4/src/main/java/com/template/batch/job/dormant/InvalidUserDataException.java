package com.template.batch.job.dormant;

/**
 * 회원 데이터 이상. 휴면 Job 에서 skip 대상 예외로 쓴다.
 * 메시지는 skip 내역(BATCH_HISTORY.RESULT_MESSAGE)에 그대로 실리므로 짧게 쓴다.
 */
public class InvalidUserDataException extends RuntimeException {

  public InvalidUserDataException(String message) {
    super(message);
  }
}
