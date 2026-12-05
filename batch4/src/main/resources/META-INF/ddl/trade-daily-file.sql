-- 거래내역 일마감 파일 Job(tradeExportJob / tradeLoadJob) 운영 DDL (MySQL / MariaDB)

-- [master] 보내는 쪽 원천
CREATE TABLE IF NOT EXISTS TRADE
(
    TRADE_NO       VARCHAR(11) PRIMARY KEY,   -- 거래번호
    TRADE_DATE     DATE        NOT NULL,      -- 마감 기준 거래일자 (거래일시의 날짜와 다를 수 있음)
    PRODUCT_CODE   VARCHAR(14) NOT NULL,
    TRADE_CODE     VARCHAR(2)  NOT NULL,
    AMOUNT         BIGINT      NOT NULL,
    TRADE_DATETIME TIMESTAMP   NOT NULL
);
CREATE INDEX IX_TRADE_01 ON TRADE (TRADE_DATE, TRADE_NO);

-- [slave] 받는 쪽 수신 (일자 단위 교체)
CREATE TABLE IF NOT EXISTS TRADE_RECV
(
    TRADE_NO       VARCHAR(11) PRIMARY KEY,
    TRADE_DATE     DATE        NOT NULL,      -- H 레코드의 거래일자
    PRODUCT_CODE   VARCHAR(14) NOT NULL,
    TRADE_CODE     VARCHAR(2)  NOT NULL,
    AMOUNT         BIGINT      NOT NULL,
    TRADE_DATETIME TIMESTAMP   NOT NULL,
    FILE_NAME      VARCHAR(40) NOT NULL,      -- 적재한 파일명
    RECV_DATE      TIMESTAMP   NOT NULL       -- 적재 시각
);
CREATE INDEX IX_TRADE_RECV_01 ON TRADE_RECV (TRADE_DATE);
