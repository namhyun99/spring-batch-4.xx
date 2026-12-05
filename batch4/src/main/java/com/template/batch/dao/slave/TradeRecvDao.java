package com.template.batch.dao.slave;

import com.template.batch.entity.slave.TradeRecv;
import org.apache.ibatis.annotations.Flush;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.executor.BatchResult;

import java.time.LocalDate;
import java.util.List;

/**
 * 수신 거래내역 (적재 Job).
 */
@Mapper
public interface TradeRecvDao {

  /** TRADE_NO 기준 upsert: 재시작·재실행 시 중복을 막는다 */
  int upsert(TradeRecv item);

  /**
   * BATCH executor 에 쌓인 SQL 을 즉시 실행한다.
   * 호출하지 않으면 커밋 시점에야 실행돼 DB 오류가 Step 재시도 범위 밖에서 발생한다.
   */
  @Flush
  List<BatchResult> flush();

  /**
   * 일자 단위 교체: 적재 전에 그 일자 수신분을 지운다.
   * BATCH executor 라 반환값은 실제 건수가 아니다. 건수가 필요하면 flush() 결과의 updateCounts 를 쓴다.
   */
  int deleteByTradeDate(@Param("tradeDate") LocalDate tradeDate);

  List<TradeRecv> findByTradeDate(@Param("tradeDate") LocalDate tradeDate);
}
