package com.template.batch.dao.master;

import com.template.batch.entity.master.Trade;
import com.template.batch.entity.master.TradeDaySummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 거래내역 원천 조회 (추출 Job).
 */
@Mapper
public interface TradeDao {

  /** 거래일자 건수·금액 합계 (0건이면 0, 0) */
  TradeDaySummary summarizeByTradeDate(@Param("tradeDate") LocalDate tradeDate);

  /** 거래일자 거래, 거래번호 순. 커서 reader 도 같은 query id 를 사용한다. */
  List<Trade> findByTradeDate(@Param("tradeDate") LocalDate tradeDate);
}
