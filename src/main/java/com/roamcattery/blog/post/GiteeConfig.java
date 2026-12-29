package com.roamcattery.blog.post;

public class GiteeConfig {

    private String repo;
    private String branch;
    private String path;
    private String clientId;
    private boolean clientSecretConfigured;
    private boolean connected;
    private String login;
    private String autoSyncInterval;
    private String autoSyncLabel;

    public String getRepo() {
        return repo;
    }

    public void setRepo(String repo) {
        this.repo = repo;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public boolean isClientSecretConfigured() {
        return clientSecretConfigured;
    }

    public void setClientSecretConfigured(boolean clientSecretConfigured) {
        this.clientSecretConfigured = clientSecretConfigured;
    }

    public boolean isConnected() {
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getAutoSyncInterval() {
        return autoSyncInterval;
    }

    public void setAutoSyncInterval(String autoSyncInterval) {
        this.autoSyncInterval = autoSyncInterval;
    }

    public String getAutoSyncLabel() {
        return autoSyncLabel;
    }

    public void setAutoSyncLabel(String autoSyncLabel) {
        this.autoSyncLabel = autoSyncLabel;
    }
}
