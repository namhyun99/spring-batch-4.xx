package com.template.batch.job.dormant;

/**
 * BATCH_HISTORY.RESULT_MESSAGE 조립.
 * 형식: [실패 Step] 오류 | 처리 n / 성공 n / skip n / 플래그 갱신 n | skip: U001(사유), ... 외 n건
 */
public final class BatchHistoryMessage {

  /** RESULT_MESSAGE 컬럼 크기 */
  public static final int MAX_LENGTH = 4000;

  private BatchHistoryMessage() {
  }

  public static String success(int total, int process, int unprocess, int flagged, String skipDetails, int skipTotal) {
    return truncate(summary(total, process, unprocess, flagged, skipDetails, skipTotal));
  }

  public static String failure(String stepName, String error, int total, int process, int unprocess, int flagged,
                               String skipDetails, int skipTotal) {
    return truncate("[" + stepName + "] " + error + " | "
            + summary(total, process, unprocess, flagged, skipDetails, skipTotal));
  }

  private static String summary(int total, int process, int unprocess, int flagged, String skipDetails, int skipTotal) {
    StringBuilder sb = new StringBuilder()
            .append("처리 ").append(total)
            .append(" / 성공 ").append(process)
            .append(" / skip ").append(unprocess)
            .append(" / 플래그 갱신 ").append(flagged);

    if (skipDetails != null && !skipDetails.isEmpty()) {
      sb.append(" | skip: ").append(skipDetails);
      // 보관하지 못한 나머지 건수
      int rest = skipTotal - skipDetails.split(", ").length;
      if (rest > 0) {
        sb.append(" 외 ").append(rest).append("건");
      }
    }
    return sb.toString();
  }

  private static String truncate(String message) {
    return message.length() > MAX_LENGTH ? message.substring(0, MAX_LENGTH) : message;
  }
}
