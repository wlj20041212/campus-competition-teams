CREATE TABLE IF NOT EXISTS member_profile (
    username VARCHAR(32) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(32) NOT NULL,
    major VARCHAR(60) NOT NULL,
    bio VARCHAR(300) NOT NULL,
    skills VARCHAR(500) NOT NULL,
    availability VARCHAR(150) NOT NULL
);

CREATE TABLE IF NOT EXISTS recruitment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner VARCHAR(32) NOT NULL,
    title VARCHAR(80) NOT NULL,
    competition VARCHAR(80) NOT NULL,
    category VARCHAR(30) NOT NULL,
    deadline DATE NOT NULL,
    description VARCHAR(1200) NOT NULL,
    availability VARCHAR(150) NOT NULL,
    CONSTRAINT recruitment_owner_fk FOREIGN KEY (owner) REFERENCES member_profile(username)
);

CREATE TABLE IF NOT EXISTS initial_recruitment (
    event_key VARCHAR(32) PRIMARY KEY,
    team_id BIGINT NOT NULL UNIQUE,
    CONSTRAINT initial_recruitment_fk FOREIGN KEY (team_id) REFERENCES recruitment(id)
);

CREATE TABLE IF NOT EXISTS recruitment_role (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    team_id BIGINT NOT NULL,
    role_name VARCHAR(32) NOT NULL,
    required_skills VARCHAR(500) NOT NULL,
    seats INT NOT NULL,
    UNIQUE (team_id, role_name),
    CONSTRAINT recruitment_role_team_fk FOREIGN KEY (team_id) REFERENCES recruitment(id)
);

CREATE TABLE IF NOT EXISTS team_application (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    team_id BIGINT NOT NULL,
    applicant VARCHAR(32) NOT NULL,
    message VARCHAR(300) NOT NULL,
    skills VARCHAR(500) NOT NULL,
    availability VARCHAR(150) NOT NULL,
    status VARCHAR(16) NOT NULL,
    assigned_role BIGINT,
    UNIQUE (team_id, applicant),
    CONSTRAINT application_team_fk FOREIGN KEY (team_id) REFERENCES recruitment(id),
    CONSTRAINT application_member_fk FOREIGN KEY (applicant) REFERENCES member_profile(username),
    CONSTRAINT application_role_fk FOREIGN KEY (assigned_role) REFERENCES recruitment_role(id)
);

CREATE TABLE IF NOT EXISTS member_access (
    username VARCHAR(32) PRIMARY KEY,
    is_admin BOOLEAN NOT NULL DEFAULT FALSE,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    suspended BOOLEAN NOT NULL DEFAULT FALSE,
    session_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT member_access_fk FOREIGN KEY (username) REFERENCES member_profile(username)
);

CREATE TABLE IF NOT EXISTS account_code (
    fingerprint VARCHAR(64) PRIMARY KEY,
    username VARCHAR(32) NOT NULL,
    purpose VARCHAR(16) NOT NULL,
    issued_by VARCHAR(32) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP,
    CONSTRAINT account_code_issuer_fk FOREIGN KEY (issued_by) REFERENCES member_profile(username)
);

CREATE TABLE IF NOT EXISTS recruitment_state (
    team_id BIGINT PRIMARY KEY,
    closed BOOLEAN NOT NULL DEFAULT FALSE,
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT recruitment_state_fk FOREIGN KEY (team_id) REFERENCES recruitment(id)
);

CREATE TABLE IF NOT EXISTS member_notice (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipient VARCHAR(32) NOT NULL,
    team_id BIGINT,
    title VARCHAR(80) NOT NULL,
    content VARCHAR(380) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    seen BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT notice_recipient_fk FOREIGN KEY (recipient) REFERENCES member_profile(username),
    CONSTRAINT notice_team_fk FOREIGN KEY (team_id) REFERENCES recruitment(id)
);

CREATE TABLE IF NOT EXISTS preparation_task (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    team_id BIGINT NOT NULL,
    title VARCHAR(80) NOT NULL,
    details VARCHAR(600) NOT NULL,
    assignee VARCHAR(32) NOT NULL,
    due_date DATE NOT NULL,
    status VARCHAR(16) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT preparation_team_fk FOREIGN KEY (team_id) REFERENCES recruitment(id),
    CONSTRAINT preparation_member_fk FOREIGN KEY (assignee) REFERENCES member_profile(username)
);

CREATE TABLE IF NOT EXISTS preparation_feed (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    team_id BIGINT NOT NULL,
    author VARCHAR(32) NOT NULL,
    content VARCHAR(500) NOT NULL,
    is_message BOOLEAN NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT feed_team_fk FOREIGN KEY (team_id) REFERENCES recruitment(id),
    CONSTRAINT feed_author_fk FOREIGN KEY (author) REFERENCES member_profile(username)
);

CREATE TABLE IF NOT EXISTS team_favorite (
    team_id BIGINT NOT NULL,
    username VARCHAR(32) NOT NULL,
    PRIMARY KEY (team_id, username),
    CONSTRAINT favorite_team_fk FOREIGN KEY (team_id) REFERENCES recruitment(id),
    CONSTRAINT favorite_member_fk FOREIGN KEY (username) REFERENCES member_profile(username)
);
