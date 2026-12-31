CREATE TABLE IF NOT EXISTS member_identity (
    username VARCHAR(32) PRIMARY KEY,
    account_type VARCHAR(12) NOT NULL,
    email VARCHAR(254) UNIQUE,
    CONSTRAINT identity_member_fk FOREIGN KEY (username) REFERENCES member_profile(username)
);
