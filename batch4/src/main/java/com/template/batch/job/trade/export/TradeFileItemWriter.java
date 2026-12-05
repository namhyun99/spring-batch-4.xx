package com.template.batch.job.trade.export;

import com.template.batch.job.trade.file.TradeDetail;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.job.trade.file.TradeFileName;
import com.template.batch.job.trade.file.TradeHeader;
import com.template.batch.job.trade.file.TradeTrailer;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemStreamSupport;
import org.springframework.batch.item.ItemStreamWriter;
import org.springframework.batch.item.file.FlatFileItemWriter;
import org.springframework.batch.item.file.builder.FlatFileItemWriterBuilder;
import org.springframework.core.io.FileSystemResource;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.template.batch.job.trade.file.TradeFileLayout.MAX_DETAIL_PER_FILE;

/**
 * D 레코드를 파일당 5000건씩 나눠 TRADE_{일자}_{순번}.dat.tmp 로 쓴다.
 * 파일마다 H(순번/전체 파일 수)로 시작해 F(그 파일 건수·합계)로 끝난다.
 *
 * MultiResourceItemWriter 를 쓰지 않는 이유: 파일 경계(이전 파일을 닫은 직후)에서 실패하면
 * 재시작 시 이전 파일의 저장 상태로 아직 없는 다음 파일을 재시작 모드로 열어 실패한다(4.3).
 * 여기서는 파일이 열려 있었는지 저장해 두고, 열려 있던 파일만 이어 쓰고 아니면 다음 쓰기 때 새로 연다.
 * 파일별 FlatFileItemWriter 는 이름에 순번을 넣어 상태 키가 파일끼리 섞이지 않게 한다.
 */
public class TradeFileItemWriter extends ItemStreamSupport implements ItemStreamWriter<TradeDetail> {

  private static final String SEQ_KEY = "seq";
  private static final String COUNT_KEY = "count";
  private static final String SUM_KEY = "sum";
  private static final String OPENED_KEY = "opened";

  private final Path dir;
  private final LocalDate tradeDate;
  private final int totalFiles;
  private final TradeFileCodec codec;

  /** 지금 쓰는(또는 다음에 열) 파일 순번 */
  private int seq = 1;
  /** 지금 파일의 D 건수·합계 — F 에 쓰고, 재시작 시 복원한다 */
  private long count;
  private long sum;
  /** 열려 있는 파일 writer, 없으면 null */
  private FlatFileItemWriter<TradeDetail> delegate;

  public TradeFileItemWriter(Path dir, LocalDate tradeDate, int totalFiles, TradeFileCodec codec) {
    this.dir = dir;
    this.tradeDate = tradeDate;
    this.totalFiles = totalFiles;
    this.codec = codec;
    setName("tradeFileItemWriter");
  }

  @Override
  public void open(ExecutionContext executionContext) {
    super.open(executionContext);
    seq = executionContext.getInt(getExecutionContextKey(SEQ_KEY), 1);
    count = executionContext.getLong(getExecutionContextKey(COUNT_KEY), 0L);
    sum = executionContext.getLong(getExecutionContextKey(SUM_KEY), 0L);
    // 재시작: 마지막 커밋 때 쓰던 파일이 있으면 커밋 위치부터 이어 쓴다(그 뒤 내용은 잘라낸다)
    if ("Y".equals(executionContext.getString(getExecutionContextKey(OPENED_KEY), "N"))) {
      openFile(executionContext);
    }
  }

  @Override
  public void write(List<? extends TradeDetail> items) throws Exception {
    int from = 0;
    while (from < items.size()) {
      if (delegate == null) {
        openFile(new ExecutionContext());
      }
      int size = (int) Math.min(items.size() - from, MAX_DETAIL_PER_FILE - count);
      List<? extends TradeDetail> part = items.subList(from, from + size);
      delegate.write(part);
      for (TradeDetail d : part) {
        count++;
        sum += d.getAmount();
      }
      from += size;

      if (count == MAX_DETAIL_PER_FILE) {
        // F 를 쓰고 닫은 뒤 다음 순번으로 — 다음 파일은 실제로 쓸 D 가 있을 때 연다(빈 파일 방지)
        delegate.close();
        delegate = null;
        seq++;
        count = 0;
        sum = 0;
      }
    }
  }

  @Override
  public void update(ExecutionContext executionContext) {
    super.update(executionContext);
    executionContext.putInt(getExecutionContextKey(SEQ_KEY), seq);
    executionContext.putLong(getExecutionContextKey(COUNT_KEY), count);
    executionContext.putLong(getExecutionContextKey(SUM_KEY), sum);
    executionContext.putString(getExecutionContextKey(OPENED_KEY), delegate != null ? "Y" : "N");
    if (delegate != null) {
      delegate.update(executionContext);
    }
  }

  @Override
  public void close() {
    super.close();
    // 정상 종료면 마지막 파일의 F 를 쓴다. 실패 후 close 로 쓰인 F 는 재시작 때 커밋 위치로 잘려 나간다.
    if (delegate != null) {
      delegate.close();
      delegate = null;
    }
  }

  private void openFile(ExecutionContext executionContext) {
    final int fileSeq = seq;
    delegate = new FlatFileItemWriterBuilder<TradeDetail>()
            .name("tradeFile" + fileSeq)
            .resource(new FileSystemResource(dir.resolve(TradeFileName.tmpOf(tradeDate, fileSeq)).toFile()))
            .encoding("UTF-8")
            .lineSeparator("\n")
            .lineAggregator(codec.detailAggregator())
            .headerCallback(out -> out.write(codec.formatHeader(
                    new TradeHeader(tradeDate, LocalDateTime.now(), fileSeq, totalFiles))))
            .footerCallback(out -> out.write(codec.formatTrailer(new TradeTrailer(count, sum)) + "\n"))
            .shouldDeleteIfExists(true)
            .build();
    delegate.open(executionContext);
  }
}
