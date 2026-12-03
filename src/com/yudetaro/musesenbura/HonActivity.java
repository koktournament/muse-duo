package com.yudetaro.musesenbura;
public class HonActivity extends ProfileWebActivity {
    @Override protected String dataDirSuffix() { return "hon"; }
    @Override protected boolean isHon() { return true; }
    @Override protected Class<?> otherActivityClass() { return SubActivity.class; }
}
