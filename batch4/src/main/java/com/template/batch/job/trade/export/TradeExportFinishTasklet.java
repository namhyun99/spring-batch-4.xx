package com.template.batch.job.trade.export;

import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeFileProperties;
import com.template.batch.job.trade.TradeFiles;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.job.trade.file.TradeFileLayout;
import com.template.batch.job.trade.file.TradeFileName;
import com.template.batch.job.trade.file.TradeHeader;
import com.template.batch.job.trade.file.TradeRecord;
import com.template.batch.job.trade.file.TradeTrailer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.repeat.RepeatStatus;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 추출 마무리: 파일 수와 F 건수·합계 합을 DB 값과 대조한 뒤 .dat.tmp → .dat 로 이름을 바꾼다.
 * 0건이면 H/F 만 있는 파일 하나를 만든다. 이름 변경 도중 실패해 재시작해도 이미 바뀐 .dat 를 이어서 인정한다.
 */
@Slf4j
@RequiredArgsConstructor
public class TradeExportFinishTasklet implements Tasklet {

  /** F 레코드 + 줄 구분자 */
  private static final int TRAILER_BYTES = TradeFileLayout.RECORD_LENGTH + 1;

  private final TradeFileProperties properties;
  private final TradeFileCodec codec;

  @Override
  public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) throws Exception {
    StepExecution stepExecution = chunkContext.getStepContext().getStepExecution();
    LocalDate tradeDate = LocalDate.parse(stepExecution.getJobParameters().getString(TradeExecutionKey.TRADE_DATE));
    ExecutionContext jobContext = stepExecution.getJobExecution().getExecutionContext();
    long totalCount = jobContext.getLong(TradeExecutionKey.TOTAL_COUNT);
    long totalSum = jobContext.getLong(TradeExecutionKey.TOTAL_SUM);
    int totalFiles = jobContext.getInt(TradeExecutionKey.TOTAL_FILES);
    Path dir = properties.getExportDir();

    if (totalCount == 0) {
      writeEmptyFile(dir.resolve(TradeFileName.tmpOf(tradeDate, 1)), tradeDate);
    }

    List<Path> files = filesBySeq(dir, tradeDate, totalFiles);

    long count = 0;
    long sum = 0;
    for (Path file : files) {
      TradeTrailer trailer = readTrailer(file);
      count += trailer.getCount();
      sum += trailer.getAmountSum();
    }
    if (count != totalCount || sum != totalSum) {
      throw new TradeExportException(String.format("F 합계 불일치: 건수 %d(DB %d), 합계 %d(DB %d)", count, totalCount, sum, totalSum));
    }

    long size = 0;
    for (Path file : files) {
      Path dat = file;
      if (file.getFileName().toString().endsWith(TradeFileName.TMP_SUFFIX)) {
        String name = file.getFileName().toString();
        dat = Files.move(file, file.resolveSibling(name.substring(0, name.length() - TradeFileName.TMP_SUFFIX.length())));
      }
      size += Files.size(dat);
    }
    jobContext.putInt(TradeExecutionKey.FILE_COUNT, files.size());
    jobContext.putLong(TradeExecutionKey.FILE_SIZE, size);

    log.info("거래내역 추출 완료: 일자={}, 파일 수={}, 건수={}, 합계={}, 크기={}", tradeDate, files.size(), count, sum, size);
    return RepeatStatus.FINISHED;
  }

  /** 순번 1 ~ 전체 파일 수: 작성 중(.tmp) 파일, 이전 마무리 시도에서 이미 바뀐 .dat 순으로 찾는다 */
  private List<Path> filesBySeq(Path dir, LocalDate tradeDate, int totalFiles) throws IOException {
    List<Path> files = new ArrayList<>();
    for (int seq = 1; seq <= totalFiles; seq++) {
      Path tmp = dir.resolve(TradeFileName.tmpOf(tradeDate, seq));
      Path dat = dir.resolve(TradeFileName.of(tradeDate, seq));
      if (Files.exists(tmp)) {
        files.add(tmp);
      } else if (Files.exists(dat)) {
        files.add(dat);
      } else {
        throw new TradeExportException("파일 없음: " + TradeFileName.of(tradeDate, seq));
      }
    }

    String prefix = TradeFileName.prefix(tradeDate);
    String tmpSuffix = TradeFileName.EXTENSION + TradeFileName.TMP_SUFFIX;
    List<Path> extra = TradeFiles.list(dir, name -> name.startsWith(prefix) && name.endsWith(tmpSuffix)
            && TradeFileName.seqOf(name.substring(0, name.length() - TradeFileName.TMP_SUFFIX.length())) > totalFiles);
    if (!extra.isEmpty()) {
      throw new TradeExportException("파일 수 불일치: 예상 " + totalFiles + "개, 초과 파일 " + extra.get(0).getFileName());
    }
    return files;
  }

  /** 파일 끝 51바이트(F + LF)를 F 레코드로 읽는다 */
  private TradeTrailer readTrailer(Path file) throws Exception {
    byte[] bytes = new byte[TRAILER_BYTES];
    try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
      if (raf.length() < TRAILER_BYTES) {
        throw new TradeExportException("F 레코드 없음: " + file.getFileName());
      }
      raf.seek(raf.length() - TRAILER_BYTES);
      raf.readFully(bytes);
    }
    String tail = new String(bytes, StandardCharsets.UTF_8);
    TradeRecord record = codec.lineMapper().mapLine(tail.substring(0, TradeFileLayout.RECORD_LENGTH), 0);
    if (!tail.endsWith("\n") || !(record instanceof TradeTrailer)) {
      throw new TradeExportException("F 레코드 없음: " + file.getFileName());
    }
    return (TradeTrailer) record;
  }

  private void writeEmptyFile(Path file, LocalDate tradeDate) throws IOException {
    Files.createDirectories(file.getParent());
    String content = codec.formatHeader(new TradeHeader(tradeDate, LocalDateTime.now(), 1, 1)) + "\n"
            + codec.formatTrailer(new TradeTrailer(0, 0)) + "\n";
    Files.write(file, content.getBytes(StandardCharsets.UTF_8));
  }
}
