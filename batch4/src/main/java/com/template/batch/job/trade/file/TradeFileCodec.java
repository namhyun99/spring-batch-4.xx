package com.template.batch.job.trade.file;

import org.springframework.batch.item.file.FlatFileParseException;
import org.springframework.batch.item.file.LineMapper;
import org.springframework.batch.item.file.mapping.FieldSetMapper;
import org.springframework.batch.item.file.mapping.PatternMatchingCompositeLineMapper;
import org.springframework.batch.item.file.transform.FieldSet;
import org.springframework.batch.item.file.transform.FixedLengthTokenizer;
import org.springframework.batch.item.file.transform.FormatterLineAggregator;
import org.springframework.batch.item.file.transform.IncorrectLineLengthException;
import org.springframework.batch.item.file.transform.LineAggregator;
import org.springframework.batch.item.file.transform.LineTokenizer;
import org.springframework.batch.item.file.transform.Range;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import static com.template.batch.job.trade.file.TradeFileLayout.*;

/**
 * 거래내역 고정 길이 레코드 ↔ 객체 변환 (보내는 쪽·받는 쪽 공용, 상태 없음).
 * 숫자는 앞을 0으로, 문자는 뒤를 공백으로 채운다.
 */
@Component
public class TradeFileCodec {

  /** H/F 뒤 예비 영역 길이 */
  private static final int HEADER_FILLER = RECORD_LENGTH - 1 - DATE_LENGTH - DATETIME_LENGTH - SEQ_LENGTH * 2;
  private static final int TRAILER_FILLER = RECORD_LENGTH - 1 - COUNT_LENGTH - SUM_LENGTH;

  private static final String HEADER_FORMAT = "H%s%s%0" + SEQ_LENGTH + "d%0" + SEQ_LENGTH + "d%" + HEADER_FILLER + "s";
  private static final String TRAILER_FORMAT = "F%0" + COUNT_LENGTH + "d%0" + SUM_LENGTH + "d%" + TRAILER_FILLER + "s";
  private static final String DETAIL_FORMAT = "D%-" + PRODUCT_CODE_LENGTH + "s%-" + TRADE_CODE_LENGTH + "s%0" + AMOUNT_LENGTH
          + "d%s%-" + TRADE_NO_LENGTH + "s";

  private static final Pattern DIGITS = Pattern.compile("\\d+");

  public String formatHeader(TradeHeader h) {
    return String.format(HEADER_FORMAT, h.getTradeDate().format(DATE), h.getCreatedAt().format(DATETIME),
            h.getFileSeq(), h.getTotalFiles(), "");
  }

  public String formatTrailer(TradeTrailer t) {
    return String.format(TRAILER_FORMAT, t.getCount(), t.getAmountSum(), "");
  }

  /** D 레코드 aggregator — 결과가 50자가 아니면(필드 길이 초과) IllegalStateException */
  public LineAggregator<TradeDetail> detailAggregator() {
    FormatterLineAggregator<TradeDetail> aggregator = new FormatterLineAggregator<>();
    aggregator.setFormat(DETAIL_FORMAT);
    aggregator.setMinimumLength(RECORD_LENGTH);
    aggregator.setMaximumLength(RECORD_LENGTH);
    aggregator.setFieldExtractor(d -> new Object[]{
            d.getProductCode(), d.getTradeCode(), d.getAmount(), d.getTradeDateTime().format(DATETIME), d.getTradeNo()});
    return aggregator;
  }

  /** 줄 → H/D/F 레코드. 형식 오류는 TradeFileFormatException(한국어 사유) 또는 IncorrectLineLengthException */
  public LineMapper<TradeRecord> lineMapper() {
    Map<String, LineTokenizer> tokenizers = new HashMap<>();
    tokenizers.put("H*", tokenizer(1, DATE_LENGTH, DATETIME_LENGTH, SEQ_LENGTH, SEQ_LENGTH, HEADER_FILLER));
    tokenizers.put("D*", tokenizer(1, PRODUCT_CODE_LENGTH, TRADE_CODE_LENGTH, AMOUNT_LENGTH, DATETIME_LENGTH, TRADE_NO_LENGTH));
    tokenizers.put("F*", tokenizer(1, COUNT_LENGTH, SUM_LENGTH, TRAILER_FILLER));
    tokenizers.put("*", line -> {
      throw new TradeFileFormatException("알 수 없는 레코드 구분");
    });

    Map<String, FieldSetMapper<TradeRecord>> mappers = new HashMap<>();
    mappers.put("H*", fs -> new TradeHeader(date(fs, 1, "거래일자"), dateTime(fs, 2, "파일생성일시"),
            (int) number(fs, 3, "파일순번"), (int) number(fs, 4, "전체파일수")));
    mappers.put("D*", fs -> new TradeDetail(text(fs, 1), text(fs, 2), number(fs, 3, "거래금액"),
            dateTime(fs, 4, "거래일시"), text(fs, 5)));
    mappers.put("F*", fs -> new TradeTrailer(number(fs, 1, "건수"), number(fs, 2, "합계")));
    mappers.put("*", fs -> {
      throw new TradeFileFormatException("알 수 없는 레코드 구분");
    });

    PatternMatchingCompositeLineMapper<TradeRecord> delegate = new PatternMatchingCompositeLineMapper<>();
    delegate.setTokenizers(tokenizers);
    delegate.setFieldSetMappers(mappers);

    return (line, lineNumber) -> {
      checkCharacters(line);
      TradeRecord record = delegate.mapLine(line, lineNumber);
      record.setLineNumber(lineNumber);
      return record;
    };
  }

  /** 파싱 예외 → 한국어 사유 */
  public String reason(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause()) {
      if (t instanceof IncorrectLineLengthException) {
        return "줄 길이가 " + RECORD_LENGTH + "이 아님";
      }
      if (t instanceof TradeFileFormatException) {
        return t.getMessage();
      }
      if (t.getCause() == t) {
        break;
      }
    }
    Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
    if (cause instanceof FlatFileParseException || cause.getMessage() == null) {
      return cause.getClass().getSimpleName();
    }
    return cause.getMessage();
  }

  /** 50바이트 고정 길이는 ASCII 일 때만 글자 수와 같다 — 출력 가능한 ASCII 만 허용 */
  private void checkCharacters(String line) {
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c < 0x20 || c > 0x7E) {
        throw new TradeFileFormatException("허용되지 않는 문자 포함");
      }
    }
  }

  private static FixedLengthTokenizer tokenizer(int... lengths) {
    Range[] ranges = new Range[lengths.length];
    int start = 1;
    for (int i = 0; i < lengths.length; i++) {
      ranges[i] = new Range(start, start + lengths[i] - 1);
      start += lengths[i];
    }
    FixedLengthTokenizer tokenizer = new FixedLengthTokenizer();
    tokenizer.setColumns(ranges);
    tokenizer.setStrict(true);
    return tokenizer;
  }

  private static long number(FieldSet fs, int index, String name) {
    String raw = fs.readRawString(index);
    if (!DIGITS.matcher(raw).matches()) {
      throw new TradeFileFormatException(name + subjectParticle(name) + " 숫자가 아님");
    }
    return Long.parseLong(raw);
  }

  private static LocalDate date(FieldSet fs, int index, String name) {
    try {
      return LocalDate.parse(fs.readRawString(index), DATE);
    } catch (DateTimeParseException e) {
      throw new TradeFileFormatException(name + " 일자 형식 오류");
    }
  }

  private static LocalDateTime dateTime(FieldSet fs, int index, String name) {
    try {
      return LocalDateTime.parse(fs.readRawString(index), DATETIME);
    } catch (DateTimeParseException e) {
      throw new TradeFileFormatException(name + " 일시 형식 오류");
    }
  }

  /** 문자 필드: 뒤 공백 제거 */
  private static String text(FieldSet fs, int index) {
    String raw = fs.readRawString(index);
    int end = raw.length();
    while (end > 0 && raw.charAt(end - 1) == ' ') {
      end--;
    }
    return raw.substring(0, end);
  }

  /** 받침 유무에 따른 주격 조사 (거래금액이 / 건수가) */
  private static String subjectParticle(String word) {
    char last = word.charAt(word.length() - 1);
    boolean hasFinalConsonant = last >= 0xAC00 && last <= 0xD7A3 && (last - 0xAC00) % 28 != 0;
    return hasFinalConsonant ? "이" : "가";
  }
}
