package com.template.batch.job.trade.file;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 파일명 규칙: TRADE_{yyyyMMdd}_{순번3자리}.dat, 쓰는 중에는 .dat.tmp
 */
public final class TradeFileName {

  public static final String EXTENSION = ".dat";
  public static final String TMP_SUFFIX = ".tmp";

  private static final Pattern NAME = Pattern.compile("TRADE_(\\d{8})_(\\d{3})\\.dat");

  private TradeFileName() {
  }

  public static String of(LocalDate tradeDate, int seq) {
    return prefix(tradeDate) + String.format("%03d", seq) + EXTENSION;
  }

  /** 쓰는 중인 파일명: TRADE_{yyyyMMdd}_{순번}.dat.tmp */
  public static String tmpOf(LocalDate tradeDate, int seq) {
    return of(tradeDate, seq) + TMP_SUFFIX;
  }

  /** 같은 일자 파일을 찾을 때 쓰는 접두어 */
  public static String prefix(LocalDate tradeDate) {
    return "TRADE_" + tradeDate.format(TradeFileLayout.DATE) + "_";
  }

  /** 파일명에서 순번을 꺼낸다. 형식이 다르면 IllegalArgumentException */
  public static int seqOf(String fileName) {
    Matcher m = NAME.matcher(fileName);
    if (!m.matches()) {
      throw new IllegalArgumentException("거래내역 파일명 형식이 아님: " + fileName);
    }
    return Integer.parseInt(m.group(2));
  }

  /** 정식 파일명인지 (.tmp, 다른 이름 제외) */
  public static boolean matches(String fileName, LocalDate tradeDate) {
    return fileName.startsWith(prefix(tradeDate)) && NAME.matcher(fileName).matches();
  }
}
