package com.template.batch.job.trade.file;

import org.junit.jupiter.api.Test;
import org.springframework.batch.item.file.FlatFileParseException;
import org.springframework.batch.item.file.LineMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class TradeFileCodecTest {

  private static final String VALID_DETAIL = "DP0000000000001010001500020261204093015T0000000001";

  private final TradeFileCodec codec = new TradeFileCodec();
  private final LineMapper<TradeRecord> mapper = codec.lineMapper();

  @Test
  void header_roundTrip() throws Exception {
    TradeHeader header = new TradeHeader(LocalDate.of(2026, 12, 4), LocalDateTime.of(2026, 12, 5, 1, 2, 3), 2, 3);

    String line = codec.formatHeader(header);

    assertThat(line).hasSize(50).startsWith("H2026120420261205010203002003");
    TradeRecord parsed = mapper.mapLine(line, 1);
    assertThat(parsed).isInstanceOf(TradeHeader.class)
            .usingRecursiveComparison().ignoringFields("lineNumber").isEqualTo(header);
    assertThat(parsed.getLineNumber()).isEqualTo(1);
  }

  @Test
  void detail_roundTrip() throws Exception {
    TradeDetail detail = new TradeDetail("P0000000000001", "01", 15000, LocalDateTime.of(2026, 12, 4, 9, 30, 15), "T0000000001");

    String line = codec.detailAggregator().aggregate(detail);

    assertThat(line).isEqualTo(VALID_DETAIL);
    TradeRecord parsed = mapper.mapLine(line, 7);
    assertThat(parsed).isInstanceOf(TradeDetail.class)
            .usingRecursiveComparison().ignoringFields("lineNumber").isEqualTo(detail);
    assertThat(parsed.getLineNumber()).isEqualTo(7);
  }

  @Test
  void trailer_roundTrip() throws Exception {
    String line = codec.formatTrailer(new TradeTrailer(2, 4000));

    assertThat(line).isEqualTo("F" + "00000002" + "000000000004000" + spaces(26));
    TradeTrailer parsed = (TradeTrailer) mapper.mapLine(line, 9);
    assertThat(parsed.getCount()).isEqualTo(2);
    assertThat(parsed.getAmountSum()).isEqualTo(4000);
  }

  @Test
  void detail_productCodeShorter_paddedRight() throws Exception {
    TradeDetail detail = new TradeDetail("P1", "01", 1, LocalDateTime.of(2026, 12, 4, 9, 0, 0), "T0000000001");

    String line = codec.detailAggregator().aggregate(detail);

    assertThat(line).hasSize(50).startsWith("DP1" + spaces(12) + "01");
    assertThat(((TradeDetail) mapper.mapLine(line, 1)).getProductCode()).isEqualTo("P1");
  }

  @Test
  void parse_wrongLength_fails() {
    assertThat(reasonOf(VALID_DETAIL.substring(0, 49))).isEqualTo("줄 길이가 50이 아님");
  }

  @Test
  void parse_nonNumericAmount_fails() {
    String line = VALID_DETAIL.substring(0, 17) + "0000A000" + VALID_DETAIL.substring(25);
    assertThat(reasonOf(line)).isEqualTo("거래금액이 숫자가 아님");
  }

  @Test
  void parse_badDateTime_fails() {
    String line = VALID_DETAIL.substring(0, 25) + "20261332093015" + VALID_DETAIL.substring(39);
    assertThat(reasonOf(line)).isEqualTo("거래일시 일시 형식 오류");
  }

  @Test
  void parse_nonExistentDate_fails() {
    // 2월 31일 같은 없는 날짜를 말일로 보정하지 않고 오류로 본다
    String line = VALID_DETAIL.substring(0, 25) + "20260231093015" + VALID_DETAIL.substring(39);
    assertThat(reasonOf(line)).isEqualTo("거래일시 일시 형식 오류");
  }

  @Test
  void parse_unknownType_fails() {
    assertThat(reasonOf("X" + spaces(49))).isEqualTo("알 수 없는 레코드 구분");
  }

  @Test
  void parse_nonAsciiCharacter_fails() {
    // 한글 1자는 UTF-8 3바이트라 글자 수가 50이어도 50바이트 레코드가 아니다
    String line = "D가" + VALID_DETAIL.substring(2);
    assertThat(reasonOf(line)).isEqualTo("허용되지 않는 문자 포함");
  }

  @Test
  void reason_unwrapsFlatFileParseException() {
    String line = VALID_DETAIL.substring(0, 17) + "0000A000" + VALID_DETAIL.substring(25);
    Throwable e = catchThrowable(() -> mapper.mapLine(line, 3));

    assertThat(codec.reason(new FlatFileParseException("x", e, line, 3))).isEqualTo("거래금액이 숫자가 아님");
  }

  private String reasonOf(String line) {
    Throwable e = catchThrowable(() -> mapper.mapLine(line, 1));
    assertThat(e).as("파싱 실패가 나야 한다").isNotNull();
    return codec.reason(e);
  }

  private static String spaces(int n) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < n; i++) {
      sb.append(' ');
    }
    return sb.toString();
  }
}
