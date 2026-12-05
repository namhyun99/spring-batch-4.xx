package com.template.batch.job.trade.load;

import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeFileProperties;
import com.template.batch.job.trade.TradeFiles;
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
import java.util.List;

/**
 * 적재 준비: 받은 파일을 작업 폴더로 옮겨 고정하고 처리할 파일 목록을 저장한다.
 * - inbox 에 그 일자 .dat 가 있으면: 작업 폴더의 기존 파일을 백업하고 새 파일을 옮긴다
 * - inbox 에 없고 작업 폴더에 있으면: 그 파일로 다시 처리한다 (재실행)
 * - 둘 다 없으면 실패. .tmp(보내는 중)·다른 일자 파일은 건드리지 않는다
 */
@Slf4j
@RequiredArgsConstructor
public class TradeLoadPrepareTasklet implements Tasklet {

  private final TradeFileProperties properties;

  @Override
  public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) throws Exception {
    StepExecution stepExecution = chunkContext.getStepContext().getStepExecution();
    LocalDate tradeDate = LocalDate.parse(stepExecution.getJobParameters().getString(TradeExecutionKey.TRADE_DATE));
    Path workDir = TradeLoadFiles.workDir(properties, tradeDate);

    List<Path> received = TradeFiles.list(properties.getInboxDir(), name -> TradeFileName.matches(name, tradeDate));
    if (!received.isEmpty()) {
      for (Path old : TradeFiles.list(workDir, name -> true)) {
        TradeFiles.backup(old, properties.getBackupDir());
      }
      Files.createDirectories(workDir);
      for (Path file : received) {
        Files.move(file, workDir.resolve(file.getFileName()));
      }
      log.info("받은 파일 {}개를 작업 폴더로 이동: {}", received.size(), workDir);
    }

    List<Path> files = TradeLoadFiles.list(workDir, tradeDate);
    if (files.isEmpty()) {
      throw TradeFileValidationException.of("파일 없음");
    }

    long size = 0;
    for (Path file : files) {
      size += Files.size(file);
    }
    ExecutionContext jobContext = stepExecution.getJobExecution().getExecutionContext();
    jobContext.putString(TradeExecutionKey.FILE_LIST, TradeLoadFiles.describe(files));
    jobContext.putInt(TradeExecutionKey.FILE_COUNT, files.size());
    jobContext.putLong(TradeExecutionKey.FILE_SIZE, size);

    log.info("거래내역 적재 준비: 일자={}, 파일 수={}, 크기={}", tradeDate, files.size(), size);
    return RepeatStatus.FINISHED;
  }
}
