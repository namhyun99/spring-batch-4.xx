package com.template.batch.job.trade.export;

import com.template.batch.dao.master.TradeDao;
import com.template.batch.entity.master.TradeDaySummary;
import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeFileProperties;
import com.template.batch.job.trade.TradeFiles;
import com.template.batch.job.trade.file.TradeFileLayout;
import com.template.batch.job.trade.file.TradeFileName;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.repeat.RepeatStatus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * 추출 준비: 일자 건수·합계와 전체 파일 수를 정하고, 같은 일자의 이전 결과를 치운다.
 * - 정식 파일(.dat)은 backup-dir 로 옮기고, 남은 작성 중 파일(.dat.tmp)은 지운다.
 */
@Slf4j
@RequiredArgsConstructor
public class TradeExportPrepareTasklet implements Tasklet {

  private final TradeDao tradeDao;
  private final TradeFileProperties properties;

  @Override
  public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) throws Exception {
    StepExecution stepExecution = chunkContext.getStepContext().getStepExecution();
    LocalDate tradeDate = LocalDate.parse(stepExecution.getJobParameters().getString(TradeExecutionKey.TRADE_DATE));

    TradeDaySummary summary = tradeDao.summarizeByTradeDate(tradeDate);
    int totalFiles = TradeFileLayout.totalFiles(summary.getCount());

    ExecutionContext jobContext = stepExecution.getJobExecution().getExecutionContext();
    jobContext.putLong(TradeExecutionKey.TOTAL_COUNT, summary.getCount());
    jobContext.putLong(TradeExecutionKey.TOTAL_SUM, summary.getAmountSum());
    jobContext.putInt(TradeExecutionKey.TOTAL_FILES, totalFiles);

    Path exportDir = properties.getExportDir();
    Files.createDirectories(exportDir);
    String prefix = TradeFileName.prefix(tradeDate);
    String tmpSuffix = TradeFileName.EXTENSION + TradeFileName.TMP_SUFFIX;
    for (Path file : TradeFiles.list(exportDir, name -> name.startsWith(prefix))) {
      String name = file.getFileName().toString();
      if (name.endsWith(tmpSuffix)) {
        Files.delete(file);
      } else if (TradeFileName.matches(name, tradeDate)) {
        Path backup = TradeFiles.backup(file, properties.getBackupDir());
        log.info("이전 추출 파일 백업: {} → {}", name, backup);
      }
    }

    log.info("거래내역 추출 준비: 일자={}, 건수={}, 합계={}, 파일 수={}",
            tradeDate, summary.getCount(), summary.getAmountSum(), totalFiles);
    return RepeatStatus.FINISHED;
  }
}
