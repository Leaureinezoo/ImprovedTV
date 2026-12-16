package app.improvedtv.core.remote

/** Produit par remote/test-vectors/make-vectors.mjs (WebCrypto, Node v24.13.1) — ne pas modifier à la main. */
internal object RemoteVectors {
    const val CODE = "K7QPM3XW9T"
    const val DEVICE_ID = "A1:B2:C3:D4:E5:F6"
    const val ENCRYPTION_KEY_HEX = "3cfa5738164bf436fc2c777f13ce417a53e04489b221691cbb6c8a483c1d59b0"
    const val AUTH_HEX = "2c0dc6d9ff78e3adde3a1da5a53d3ca82d4992505be4c1c243c4394fc1bb3118"
    const val AUTH_HASH_HEX = "c1f8c3681a9ede293847ed7258d249151767c09628827735ae814b2cfea615d4"
    const val PLAINTEXT = "{\"v\":1,\"playlists\":[{\"name\":\"Salon\",\"password\":\"secret\"}]}"
    const val SEALED_BASE64 = "AQIDBAUGBwgJCgsMoVuZGtssUm9Mnl7iBaQPXjBm5NwkI6OJU8I5IzSa0UxqH+bZf5pUOjWpp17y/h87vQ0ICKHIKqC2sYKwt0SCTf2cXTqgrEvi504="
}
