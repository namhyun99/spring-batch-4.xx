package com.template.batch.job.trade.load;

import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.file.TradeDetail;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.job.trade.file.TradeFileLayout;
import com.template.batch.job.trade.file.TradeFileName;
import com.template.batch.job.trade.file.TradeHeader;
import com.template.batch.job.trade.file.TradeRecord;
import com.template.batch.job.trade.file.TradeTrailer;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemStreamReader;
import org.springframework.batch.item.file.FlatFileParseException;
import org.springframework.batch.item.file.MultiResourceItemReader;
import org.springframework.core.io.Resource;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * 받은 파일 묶음을 끝까지 읽으며 검증만 한다. 첫 오류에서 TradeFileValidationException("{파일명}:{줄번호} {사유}").
 * - 파일: 첫 줄 H, 마지막 줄 F, F 뒤 줄 없음, H 일자·순번, F 건수·합계
 * - 줄  : 길이 50, 숫자·일시 형식(코덱), 거래번호·상품코드 공백 아님
 * - 묶음: H 전체파일수 일치, 순번 1~전체파일수 모두 있음, 거래번호 중복 없음
 * 통과하면 D 건수·합계를 JobExecutionContext 에 넣는다.
 * 검증 상태를 메모리에 들고 있으므로 재시작 시 처음부터 다시 읽는다(위임 reader saveState=false).
 */
public class TradeFileValidatingReader implements ItemStreamReader<TradeRecord> {

  private final MultiResourceItemReader<TradeRecord> delegate;
  private final TradeFileCodec codec;
  private final LocalDate tradeDate;
  private final Resource[] resources;
  private final ExecutionContext jobContext;

  // 묶음 상태
  private final Set<String> seenFiles = new LinkedHashSet<>();
  private final Set<Integer> seenSeqs = new TreeSet<>();
  private final Set<String> tradeNos = new HashSet<>();
  private Integer totalFiles;
  private long totalCount;
  private long totalSum;

  // 지금 파일 상태
  private String fileName;
  private int fileSeq;
  private int lastLine;
  private boolean headerSeen;
  private boolean trailerSeen;
  private long count;
  private long sum;

  public TradeFileValidatingReader(MultiResourceItemReader<TradeRecord> delegate, TradeFileCodec codec,
                                   LocalDate tradeDate, Resource[] resources, ExecutionContext jobContext) {
    this.delegate = delegate;
    this.codec = codec;
    this.tradeDate = tradeDate;
    this.resources = resources;
    this.jobContext = jobContext;
  }

  @Override
  public TradeRecord read() throws Exception {
    TradeRecord record;
    try {
      record = delegate.read();
    } catch (Exception e) {
      throw parseFailure(e);
    }

    if (record == null) {
      if (fileName != null) {
        finishFile();
      }
      finishAll();
      return null;
    }

    String current = delegate.getCurrentResource().getFilename();
    if (!current.equals(fileName)) {
      if (fileName != null) {
        finishFile();
      }
      startFile(current);
    }
    check(record);
    return record;
  }

  private void startFile(String name) {
    fileName = name;
    fileSeq = TradeFileName.seqOf(name);
    seenFiles.add(name);
    lastLine = 0;
    headerSeen = false;
    trailerSeen = false;
    count = 0;
    sum = 0;
  }

  private void check(TradeRecord record) {
    int line = record.getLineNumber();
    lastLine = line;
    if (trailerSeen) {
      throw fail(line, "F 뒤에 줄 있음");
    }
    if (!headerSeen && !(record instanceof TradeHeader)) {
      throw fail(line, "첫 줄이 H가 아님");
    }

    if (record instanceof TradeHeader) {
      checkHeader((TradeHeader) record, line);
    } else if (record instanceof TradeDetail) {
      checkDetail((TradeDetail) record, line);
    } else if (record instanceof TradeTrailer) {
      checkTrailer((TradeTrailer) record, line);
    }
  }

  private void checkHeader(TradeHeader h, int line) {
    if (headerSeen) {
      throw fail(line, "H가 두 번 있음");
    }
    headerSeen = true;
    if (!h.getTradeDate().equals(tradeDate)) {
      throw fail(line, "H 거래일자 불일치(" + h.getTradeDate().format(TradeFileLayout.DATE) + ")");
    }
    if (h.getFileSeq() != fileSeq) {
      throw fail(line, "H 파일순번 불일치(" + h.getFileSeq() + ")");
    }
    if (totalFiles == null) {
      totalFiles = h.getTotalFiles();
    } else if (totalFiles != h.getTotalFiles()) {
      throw fail(line, "H 전체파일수 불일치(" + h.getTotalFiles() + ", 앞 파일 " + totalFiles + ")");
    }
    if (h.getFileSeq() < 1 || h.getFileSeq() > h.getTotalFiles()) {
      throw fail(line, "H 파일순번이 전체파일수 범위 밖(" + h.getFileSeq() + "/" + h.getTotalFiles() + ")");
    }
    seenSeqs.add(fileSeq);
  }

  private void checkDetail(TradeDetail d, int line) {
    if (d.getProductCode().isEmpty()) {
      throw fail(line, "상품코드 공백");
    }
    if (d.getTradeNo().isEmpty()) {
      throw fail(line, "거래번호 공백");
    }
    if (!tradeNos.add(d.getTradeNo())) {
      throw fail(line, "거래번호 중복(" + d.getTradeNo() + ")");
    }
    count++;
    sum += d.getAmount();
  }

  private void checkTrailer(TradeTrailer t, int line) {
    if (t.getCount() != count) {
      throw fail(line, "F 건수 불일치(F " + t.getCount() + ", D " + count + ")");
    }
    if (t.getAmountSum() != sum) {
      throw fail(line, "F 합계 불일치(F " + t.getAmountSum() + ", D " + sum + ")");
    }
    trailerSeen = true;
    totalCount += count;
    totalSum += sum;
  }

  private void finishFile() {
    if (!trailerSeen) {
      throw fail(lastLine, "마지막 줄이 F가 아님");
    }
  }

  private void finishAll() {
    for (Resource resource : resources) {
      if (!seenFiles.contains(resource.getFilename())) {
        throw new TradeFileValidationException(resource.getFilename(), 0, "빈 파일");
      }
    }
    for (int seq = 1; seq <= totalFiles; seq++) {
      if (!seenSeqs.contains(seq)) {
        throw TradeFileValidationException.of("순번 " + seq + " 파일 없음(전체파일수 " + totalFiles + ")");
      }
    }
    jobContext.putLong(TradeExecutionKey.TOTAL_COUNT, totalCount);
    jobContext.putLong(TradeExecutionKey.TOTAL_SUM, totalSum);
  }

  /** 위임 reader 의 파싱 실패 → 파일명·줄번호·한국어 사유 */
  private TradeFileValidationException parseFailure(Exception e) {
    Resource resource = delegate.getCurrentResource();
    String name = resource != null ? resource.getFilename() : TradeFileValidationException.NO_FILE;
    int line = e instanceof FlatFileParseException ? ((FlatFileParseException) e).getLineNumber() : 0;
    // F 다음 줄(빈 줄 포함)은 형식과 상관없이 "F 뒤에 줄 있음"
    if (name.equals(fileName) && trailerSeen) {
      return new TradeFileValidationException(name, line, "F 뒤에 줄 있음");
    }
    return new TradeFileValidationException(name, line, codec.reason(e));
  }

  private TradeFileValidationException fail(int line, String reason) {
    return new TradeFileValidationException(fileName, line, reason);
  }

  @Override
  public void open(ExecutionContext executionContext) {
    delegate.open(executionContext);
  }

  @Override
  public void update(ExecutionContext executionContext) {
    // 검증은 재시작 시 처음부터 — 상태를 저장하지 않는다
  }

  @Override
  public void close() {
    delegate.close();
  }
}
