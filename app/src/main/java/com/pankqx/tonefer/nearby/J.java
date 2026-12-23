package com.pankqx.tonefer.nearby;

import org.json.JSONException;
import org.json.JSONObject;

/** A JSON object whose errors are unchecked: a malformed message is simply a bad argument. */
public final class J {
    private final JSONObject o;

    public J() { o = new JSONObject(); }

    public J(String text) {
        try { o = new JSONObject(text); } catch (JSONException e) { throw new IllegalArgumentException("Not JSON"); }
    }

    public J put(String k, Object v) {
        try { o.put(k, v); } catch (JSONException e) { throw new IllegalArgumentException(k); }
        return this;
    }

    private Object need(String k) {
        Object v = o.opt(k);
        if (v == null || v == JSONObject.NULL) throw new IllegalArgumentException("Missing " + k);
        return v;
    }

    private Number number(String k) {
        Object v = need(k);
        if (!(v instanceof Number)) throw new IllegalArgumentException(k);
        return (Number) v;
    }

    public String getString(String k) { return need(k).toString(); }
    public int getInt(String k) { return number(k).intValue(); }
    public long getLong(String k) { return number(k).longValue(); }
    public boolean has(String k) { return o.has(k); }
    public String optString(String k) { return o.optString(k, ""); }
    public String optString(String k, String d) { return o.optString(k, d); }
    public int optInt(String k) { return o.optInt(k); }
    public long optLong(String k) { return o.optLong(k); }
    public long optLong(String k, long d) { return o.optLong(k, d); }
    public boolean optBoolean(String k) { return o.optBoolean(k); }

    @Override public String toString() { return o.toString(); }
}
