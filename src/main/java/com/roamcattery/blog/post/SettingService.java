package com.roamcattery.blog.post;

import org.springframework.stereotype.Service;

@Service
public class SettingService {

    private final SiteSettingMapper settingMapper;

    public SettingService(SiteSettingMapper settingMapper) {
        this.settingMapper = settingMapper;
    }

    public String get(String key) {
        SiteSetting setting = settingMapper.selectById(key);
        return setting == null ? null : setting.getV();
    }

    public void put(String key, String value) {
        SiteSetting setting = new SiteSetting();
        setting.setK(key);
        setting.setV(value == null ? "" : value);
        if (settingMapper.selectById(key) == null) {
            settingMapper.insert(setting);
        } else {
            settingMapper.updateById(setting);
        }
    }
}
