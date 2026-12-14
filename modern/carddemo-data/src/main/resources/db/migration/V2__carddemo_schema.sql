-- CardDemo PostgreSQL relational schema
-- Derived from core VSAM copybooks (app/cpy/), optional DB2 DDLs, and IMS DBPAUTP0 segments.

-- 1. User Security (CSUSR01Y.cpy, RECLN 80)
CREATE TABLE usrsec (
    user_id    VARCHAR(8)  PRIMARY KEY,
    first_name VARCHAR(20) NOT NULL,
    last_name  VARCHAR(20) NOT NULL,
    password   VARCHAR(8)  NOT NULL,
    user_type  VARCHAR(1)  NOT NULL
);

-- 2. Customer Data (CVCUS01Y.cpy / CUSTREC.cpy, RECLN 500)
CREATE TABLE custdat (
    cust_id             BIGINT      PRIMARY KEY,
    first_name          VARCHAR(25) NOT NULL,
    middle_name         VARCHAR(25) NOT NULL DEFAULT '',
    last_name           VARCHAR(25) NOT NULL,
    addr_line_1         VARCHAR(50) NOT NULL DEFAULT '',
    addr_line_2         VARCHAR(50) NOT NULL DEFAULT '',
    addr_line_3         VARCHAR(50) NOT NULL DEFAULT '',
    addr_state_cd       VARCHAR(2)  NOT NULL DEFAULT '',
    addr_country_cd     VARCHAR(3)  NOT NULL DEFAULT '',
    addr_zip            VARCHAR(10) NOT NULL DEFAULT '',
    phone_num_1         VARCHAR(15) NOT NULL DEFAULT '',
    phone_num_2         VARCHAR(15) NOT NULL DEFAULT '',
    ssn                 VARCHAR(9)  NOT NULL DEFAULT '',
    govt_issued_id      VARCHAR(20) NOT NULL DEFAULT '',
    dob_yyyy_mm_dd      VARCHAR(10) NOT NULL DEFAULT '',
    eft_account_id      VARCHAR(10) NOT NULL DEFAULT '',
    pri_card_holder_ind VARCHAR(1)  NOT NULL DEFAULT ' ',
    fico_credit_score   INTEGER     NOT NULL DEFAULT 0
);

-- 3. Account Data (CVACT01Y.cpy, RECLN 300)
CREATE TABLE acctdat (
    acct_id           BIGINT        PRIMARY KEY,
    active_status     VARCHAR(1)    NOT NULL,
    curr_bal          NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    credit_limit      NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    cash_credit_limit NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    open_date         VARCHAR(10)   NOT NULL DEFAULT '',
    expiration_date   VARCHAR(10)   NOT NULL DEFAULT '',
    reissue_date      VARCHAR(10)   NOT NULL DEFAULT '',
    curr_cyc_credit   NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    curr_cyc_debit    NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    addr_zip          VARCHAR(10)   NOT NULL DEFAULT '',
    group_id          VARCHAR(10)   NOT NULL DEFAULT ''
);

-- 4. Card Data (CVACT02Y.cpy, RECLN 150)
CREATE TABLE carddat (
    card_num        VARCHAR(16) PRIMARY KEY,
    acct_id         BIGINT      NOT NULL REFERENCES acctdat(acct_id),
    cvv_cd          INTEGER     NOT NULL,
    embossed_name   VARCHAR(50) NOT NULL,
    expiration_date VARCHAR(10) NOT NULL DEFAULT '',
    active_status   VARCHAR(1)  NOT NULL
);

CREATE INDEX idx_carddat_acct_id ON carddat(acct_id);

-- 5. Card Cross-Reference (CVACT03Y.cpy, RECLN 50)
CREATE TABLE cardxref (
    card_num VARCHAR(16) PRIMARY KEY,
    cust_id  BIGINT      NOT NULL REFERENCES custdat(cust_id),
    acct_id  BIGINT      NOT NULL REFERENCES acctdat(acct_id)
);

CREATE INDEX idx_cardxref_acct_id ON cardxref(acct_id);
CREATE INDEX idx_cardxref_cust_id ON cardxref(cust_id);

-- 6. Transaction Type (CVTRA03Y.cpy + TRNTYPE.ddl, RECLN 60)
CREATE TABLE trantype (
    tran_type      VARCHAR(2)  PRIMARY KEY,
    tran_type_desc VARCHAR(50) NOT NULL
);

-- 7. Transaction Category (CVTRA04Y.cpy + TRNTYCAT.ddl, RECLN 60)
CREATE TABLE trancatg (
    tran_type          VARCHAR(2)  NOT NULL REFERENCES trantype(tran_type) ON DELETE RESTRICT,
    tran_cat_cd        INTEGER     NOT NULL,
    tran_cat_type_desc VARCHAR(50) NOT NULL,
    PRIMARY KEY (tran_type, tran_cat_cd)
);

-- 8. Disclosure Group (CVTRA02Y.cpy, RECLN 50)
CREATE TABLE discgrp (
    acct_group_id VARCHAR(10)  NOT NULL,
    tran_type_cd  VARCHAR(2)   NOT NULL,
    tran_cat_cd   INTEGER      NOT NULL,
    int_rate      NUMERIC(6,2) NOT NULL DEFAULT 0.00,
    PRIMARY KEY (acct_group_id, tran_type_cd, tran_cat_cd)
);

-- 9. Transaction Category Balance (CVTRA01Y.cpy, RECLN 50)
CREATE TABLE tcatbalf (
    acct_id      BIGINT        NOT NULL,
    tran_type_cd VARCHAR(2)    NOT NULL,
    tran_cat_cd  INTEGER       NOT NULL,
    tran_cat_bal NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    PRIMARY KEY (acct_id, tran_type_cd, tran_cat_cd)
);

CREATE INDEX idx_tcatbalf_acct_id ON tcatbalf(acct_id);

-- 10. Transactions (CVTRA05Y.cpy / CVTRA06Y.cpy, RECLN 350)
CREATE TABLE transact (
    tran_id            VARCHAR(16)   PRIMARY KEY,
    tran_type_cd       VARCHAR(2)    NOT NULL,
    tran_cat_cd        INTEGER       NOT NULL,
    tran_source        VARCHAR(10)   NOT NULL DEFAULT '',
    tran_desc          VARCHAR(100)  NOT NULL DEFAULT '',
    tran_amt           NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    tran_merchant_id   BIGINT        NOT NULL DEFAULT 0,
    tran_merchant_name VARCHAR(50)   NOT NULL DEFAULT '',
    tran_merchant_city VARCHAR(50)   NOT NULL DEFAULT '',
    tran_merchant_zip  VARCHAR(10)   NOT NULL DEFAULT '',
    tran_card_num      VARCHAR(16)   NOT NULL,
    tran_orig_ts       VARCHAR(26)   NOT NULL DEFAULT '',
    tran_proc_ts       VARCHAR(26)   NOT NULL DEFAULT ''
);

CREATE INDEX idx_transact_card_num ON transact(tran_card_num);
CREATE INDEX idx_transact_proc_ts  ON transact(tran_proc_ts);

-- 11. IMS Pending Authorization Summary (DBPAUTP0 root segment PAUTSUM0 / CIPAUSMY.cpy, 100 bytes)
CREATE TABLE pending_auth_summary (
    acct_id           BIGINT        PRIMARY KEY,
    cust_id           BIGINT        NOT NULL,
    auth_status       VARCHAR(1)    NOT NULL DEFAULT ' ',
    acct_status       VARCHAR(10)   NOT NULL DEFAULT '',
    credit_limit      NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    cash_limit        NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    credit_balance    NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    cash_balance      NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    approved_auth_cnt INTEGER       NOT NULL DEFAULT 0,
    declined_auth_cnt INTEGER       NOT NULL DEFAULT 0,
    approved_auth_amt NUMERIC(11,2) NOT NULL DEFAULT 0.00,
    declined_auth_amt NUMERIC(11,2) NOT NULL DEFAULT 0.00
);

CREATE INDEX idx_pending_auth_summary_cust_id ON pending_auth_summary(cust_id);

-- 12. IMS Pending Authorization Detail (DBPAUTP0 child segment PAUTDTL1 / CIPAUDTY.cpy, 200 bytes)
CREATE TABLE pending_auth_detail (
    acct_id                BIGINT        NOT NULL REFERENCES pending_auth_summary(acct_id) ON DELETE CASCADE,
    auth_date_9c           INTEGER       NOT NULL,
    auth_time_9c           INTEGER       NOT NULL,
    auth_orig_date         VARCHAR(6)    NOT NULL DEFAULT '',
    auth_orig_time         VARCHAR(6)    NOT NULL DEFAULT '',
    card_num               VARCHAR(16)   NOT NULL DEFAULT '',
    auth_type              VARCHAR(4)    NOT NULL DEFAULT '',
    card_expiry_date       VARCHAR(4)    NOT NULL DEFAULT '',
    message_type           VARCHAR(6)    NOT NULL DEFAULT '',
    message_source         VARCHAR(6)    NOT NULL DEFAULT '',
    auth_id_code           VARCHAR(6)    NOT NULL DEFAULT '',
    auth_resp_code         VARCHAR(2)    NOT NULL DEFAULT '',
    auth_resp_reason       VARCHAR(4)    NOT NULL DEFAULT '',
    processing_code        VARCHAR(6)    NOT NULL DEFAULT '',
    transaction_amt        NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    approved_amt           NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    merchant_category_code VARCHAR(4)    NOT NULL DEFAULT '',
    acquirer_country_code  VARCHAR(3)    NOT NULL DEFAULT '',
    pos_entry_mode         INTEGER       NOT NULL DEFAULT 0,
    merchant_id            VARCHAR(15)   NOT NULL DEFAULT '',
    merchant_name          VARCHAR(22)   NOT NULL DEFAULT '',
    merchant_city          VARCHAR(13)   NOT NULL DEFAULT '',
    merchant_state         VARCHAR(2)    NOT NULL DEFAULT '',
    merchant_zip           VARCHAR(9)    NOT NULL DEFAULT '',
    transaction_id         VARCHAR(15)   NOT NULL DEFAULT '',
    match_status           VARCHAR(1)    NOT NULL DEFAULT '',
    auth_fraud             VARCHAR(1)    NOT NULL DEFAULT '',
    fraud_rpt_date         VARCHAR(8)    NOT NULL DEFAULT '',
    PRIMARY KEY (acct_id, auth_date_9c, auth_time_9c)
);

CREATE INDEX idx_pending_auth_detail_card_num ON pending_auth_detail(card_num);

-- 13. DB2 Authorization Fraud Report (AUTHFRDS.ddl + XAUTHFRD.ddl)
CREATE TABLE auth_fraud_report (
    card_num               VARCHAR(16)   NOT NULL,
    auth_ts                TIMESTAMP     NOT NULL,
    auth_type              VARCHAR(4),
    card_expiry_date       VARCHAR(4),
    message_type           VARCHAR(6),
    message_source         VARCHAR(6),
    auth_id_code           VARCHAR(6),
    auth_resp_code         VARCHAR(2),
    auth_resp_reason       VARCHAR(4),
    processing_code        VARCHAR(6),
    transaction_amt        NUMERIC(12,2),
    approved_amt           NUMERIC(12,2),
    merchant_category_code VARCHAR(4),
    acquirer_country_code  VARCHAR(3),
    pos_entry_mode         SMALLINT,
    merchant_id            VARCHAR(15),
    merchant_name          VARCHAR(22),
    merchant_city          VARCHAR(13),
    merchant_state         VARCHAR(2),
    merchant_zip           VARCHAR(9),
    transaction_id         VARCHAR(15),
    match_status           VARCHAR(1),
    auth_fraud             VARCHAR(1),
    fraud_rpt_date         DATE,
    acct_id                BIGINT,
    cust_id                BIGINT,
    PRIMARY KEY (card_num, auth_ts)
);

CREATE UNIQUE INDEX idx_auth_fraud_report_card_ts_desc ON auth_fraud_report(card_num ASC, auth_ts DESC);
CREATE INDEX idx_auth_fraud_report_acct_id ON auth_fraud_report(acct_id);
