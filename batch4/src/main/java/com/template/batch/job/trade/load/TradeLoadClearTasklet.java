package com.template.batch.job.trade.load;

import com.template.batch.dao.slave.TradeRecvDao;
import com.template.batch.job.trade.TradeExecutionKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.BatchResult;
import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.repeat.RepeatStatus;

import java.time.LocalDate;
import java.util.List;

/**
 * 일자 단위 교체: 검증을 통과한 뒤에만 그 일자 기존 수신분을 지운다.
 */
@Slf4j
@RequiredArgsConstructor
public class TradeLoadClearTasklet implements Tasklet {

  private final TradeRecvDao tradeRecvDao;

  @Override
  public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) {
    LocalDate tradeDate = LocalDate.parse(
            chunkContext.getStepContext().getStepExecution().getJobParameters().getString(TradeExecutionKey.TRADE_DATE));

    tradeRecvDao.deleteByTradeDate(tradeDate);
    // BATCH executor 라 반환값 대신 flush 결과로 실제 삭제 건수를 센다
    int deleted = 0;
    List<BatchResult> results = tradeRecvDao.flush();
    for (BatchResult result : results) {
      for (int n : result.getUpdateCounts()) {
        deleted += Math.max(n, 0);
      }
    }
    log.info("거래내역 수신분 교체: 일자={}, 삭제={}건", tradeDate, deleted);
    return RepeatStatus.FINISHED;
  }
}
