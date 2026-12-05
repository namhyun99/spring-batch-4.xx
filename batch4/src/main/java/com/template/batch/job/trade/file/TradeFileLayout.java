package com.template.batch.job.trade.file;

import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;

/**
 * 거래내역 일마감 파일 레이아웃 (UTF-8, 50바이트 고정 길이, H/D/F 레코드).
 */
public final class TradeFileLayout {

  /** 레코드 길이 (줄 구분자 제외) */
  public static final int RECORD_LENGTH = 50;
  /** 파일당 D 최대 건수 */
  public static final int MAX_DETAIL_PER_FILE = 5000;
  /** 하루 최대 파일 수 (순번 3자리) */
  public static final int MAX_FILES = 999;
  /** 필드 길이 */
  public static final int DATE_LENGTH = 8;
  public static final int DATETIME_LENGTH = 14;
  public static final int SEQ_LENGTH = 3;
  public static final int PRODUCT_CODE_LENGTH = 14;
  public static final int TRADE_CODE_LENGTH = 2;
  public static final int AMOUNT_LENGTH = 8;
  public static final int TRADE_NO_LENGTH = 11;
  public static final int COUNT_LENGTH = 8;
  public static final int SUM_LENGTH = 15;
  /** 거래금액 최대값 (8자리) */
  public static final long MAX_AMOUNT = 99_999_999L;

  /** STRICT: 2월 31일 같은 없는 날짜를 말일로 보정하지 않고 오류로 본다 (uuuu: STRICT 에서 연도 해석용) */
  public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
  public static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT);

  private TradeFileLayout() {
  }

  /** D 건수로 전체 파일 수 계산: 0건이어도 H/F 만 있는 파일 1개 */
  public static int totalFiles(long count) {
    long files = Math.max(1, (count + MAX_DETAIL_PER_FILE - 1) / MAX_DETAIL_PER_FILE);
    if (files > MAX_FILES) {
      throw new IllegalStateException("하루 최대 파일 수(" + MAX_FILES + ") 초과: " + count + "건");
    }
    return (int) files;
  }
}
