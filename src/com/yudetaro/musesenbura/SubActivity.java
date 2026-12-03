package com.yudetaro.musesenbura;
public class SubActivity extends ProfileWebActivity {
    @Override protected String dataDirSuffix() { return "sub"; }
    @Override protected boolean isHon() { return false; }
    @Override protected Class<?> otherActivityClass() { return HonActivity.class; }
}
