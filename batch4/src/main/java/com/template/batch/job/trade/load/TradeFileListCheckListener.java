package com.template.batch.job.trade.load;

import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeFileProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.StepExecutionListener;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * 적재 Step 시작 전: 작업 폴더 파일 목록(이름·크기)이 준비 Step 이 저장한 것과 같은지 확인한다.
 * 실패한 인스턴스를 작업 폴더가 바뀐 뒤 재시작하면 검증받지 않은 파일을 옛 위치부터 이어 읽게 되므로 막는다.
 */
@RequiredArgsConstructor
public class TradeFileListCheckListener implements StepExecutionListener {

  private final TradeFileProperties properties;

  @Override
  public void beforeStep(StepExecution stepExecution) {
    LocalDate tradeDate = LocalDate.parse(stepExecution.getJobParameters().getString(TradeExecutionKey.TRADE_DATE));
    String expected = stepExecution.getJobExecution().getExecutionContext().getString(TradeExecutionKey.FILE_LIST);
    Path workDir = TradeLoadFiles.workDir(properties, tradeDate);
    String actual;
    try {
      actual = TradeLoadFiles.describe(TradeLoadFiles.list(workDir, tradeDate));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    if (!expected.equals(actual)) {
      throw TradeFileValidationException.of("작업 폴더 파일 목록 불일치");
    }
  }

  @Override
  public ExitStatus afterStep(StepExecution stepExecution) {
    return null;
  }
}
