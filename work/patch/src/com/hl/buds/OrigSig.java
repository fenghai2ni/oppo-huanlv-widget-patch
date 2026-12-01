package com.hl.buds;

/**
 * 原始签名证书指纹。
 *
 * 欢律用「签名证书 DER 的 SHA-256」作为 AES-GCM 密钥，解密硬编码在代码里的
 * appKey / appSecret（见 com.oplus.melody.common.util.T.b 与 E.x）。
 * 重签名后指纹变了 → 解密出乱码 → 所有服务端接口鉴权失败 → 拿不到设备白名单，
 * 表现就是「蓝牙已连接但 App 扫不到设备、进不了耳机界面」。
 *
 * 这里硬编码原版证书（CN=OP, O=OP, 831 字节那张）的 SHA-256，供 T.b 直接返回。
 */
public final class OrigSig {

    private static final String HEX =
            "49bd5f8f3f687aa3c71e79d570034455d68945c3ec45bb5f186169b8503c8e3e";

    private static final byte[] BYTES = hex(HEX);

    private OrigSig() { }

    /** 返回原版签名指纹的副本 */
    public static byte[] sha256() {
        byte[] out = new byte[BYTES.length];
        System.arraycopy(BYTES, 0, out, 0, BYTES.length);
        return out;
    }

    private static byte[] hex(String s) {
        int n = s.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
