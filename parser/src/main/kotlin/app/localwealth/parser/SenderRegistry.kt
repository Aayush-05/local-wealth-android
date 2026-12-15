package app.localwealth.parser

import app.localwealth.core.model.AccountType

/** Known senders: Indian DLT SMS headers (the 6 letters in "AX-HDFCBK-S") and app packages. */
object SenderRegistry {
    data class Institution(val name: String, val defaultType: AccountType? = null)

    private val headers: Map<String, Institution> = buildMap {
        fun bank(name: String, vararg ids: String) = ids.forEach { put(it, Institution(name)) }
        bank("HDFC Bank", "HDFCBK", "HDFCBN", "HDFCCC", "HDFCMF")
        bank("ICICI Bank", "ICICIB", "ICICIT", "ICICIO", "ICICIC")
        bank("State Bank of India", "SBIINB", "SBIUPI", "ATMSBI", "SBMSMS", "SBIPSG", "CBSSBI", "SBICRD", "SBYONO")
        bank("Axis Bank", "AXISBK", "AXISMR", "AXISCC")
        bank("Kotak Mahindra Bank", "KOTAKB", "KMBANK", "KOTAK8")
        bank("Punjab National Bank", "PNBSMS", "PNBBNK")
        bank("Bank of Baroda", "BOBTXN", "BOBSMS", "BOBCRD", "BARODA")
        bank("Bank of India", "BOIIND", "BOIBNK")
        bank("Canara Bank", "CANBNK", "CNRBNK")
        bank("Union Bank of India", "UNIONB", "UBOIND")
        bank("IDFC FIRST Bank", "IDFCFB", "IDFCBK")
        bank("IndusInd Bank", "INDUSB", "IBLBNK")
        bank("Yes Bank", "YESBNK", "YESBKC")
        bank("Federal Bank", "FEDBNK", "FEDFIB")
        bank("AU Small Finance Bank", "AUBANK", "AUSFBL")
        bank("RBL Bank", "RBLBNK", "RBLCRD")
        bank("IDBI Bank", "IDBIBK")
        bank("Indian Bank", "INDBNK")
        bank("Indian Overseas Bank", "IOBCHN", "IOBBNK")
        bank("Central Bank of India", "CENTBK")
        bank("Standard Chartered", "SCBANK", "STANCB")
        bank("HSBC", "HSBCIN", "HSBCBK")
        bank("Citibank", "CITIBK")
        bank("DBS Bank", "DBSBNK")
        bank("Jupiter / Federal", "JUPITR")
        bank("Fi / Federal", "FIMONY")
        bank("Paytm Payments Bank", "PAYTMB", "PYTMBK")
        bank("Airtel Payments Bank", "AIRBNK")
        bank("Equitas Bank", "EQUTAS")
        bank("Ujjivan Bank", "UJJIVN")
        put("AMEXIN", Institution("American Express", AccountType.CREDIT_CARD))
        put("ONECRD", Institution("OneCard", AccountType.CREDIT_CARD))
        put("SBICRD", Institution("SBI Card", AccountType.CREDIT_CARD))
        put("SLICEC", Institution("slice", AccountType.CREDIT_CARD))
        put("PHONPE", Institution("PhonePe", AccountType.WALLET))
        put("AMZPAY", Institution("Amazon Pay", AccountType.WALLET))
        put("MOBIKW", Institution("MobiKwik", AccountType.WALLET))
        put("PAYTM", Institution("Paytm", AccountType.WALLET))
        put("CAMSMF", Institution("CAMS (Mutual Funds)", AccountType.INVESTMENT))
        put("KFINTK", Institution("KFintech (Mutual Funds)", AccountType.INVESTMENT))
        put("NSDLCA", Institution("NSDL", AccountType.INVESTMENT))
        put("CDSLIN", Institution("CDSL", AccountType.INVESTMENT))
        put("ZERODH", Institution("Zerodha", AccountType.INVESTMENT))
        put("GROWWI", Institution("Groww", AccountType.INVESTMENT))
        put("EPFOHO", Institution("EPFO", AccountType.RETIREMENT))
        put("NPSCRA", Institution("NPS", AccountType.RETIREMENT))
    }

    /** UPI and bank apps whose notifications we read (package → institution). */
    val notificationPackages: Map<String, Institution> = mapOf(
        "com.google.android.apps.nbu.paisa.user" to Institution("Google Pay"),
        "com.phonepe.app" to Institution("PhonePe"),
        "net.one97.paytm" to Institution("Paytm"),
        "in.org.npci.upiapp" to Institution("BHIM"),
        "com.dreamplug.androidapp" to Institution("CRED"),
        "in.amazon.mShop.android.shopping" to Institution("Amazon Pay"),
        "com.snapwork.hdfc" to Institution("HDFC Bank"),
        "com.csam.icici.bank.imobile" to Institution("ICICI Bank"),
        "com.sbi.lotusintouch" to Institution("State Bank of India"),
        "com.axis.mobile" to Institution("Axis Bank"),
        "com.msf.kbank.mobile" to Institution("Kotak Mahindra Bank"),
    )

    /**
     * Extracts the 6-letter header from DLT sender IDs: "AX-HDFCBK", "VM-ICICIB-S", "JD-SBIUPI-T".
     * Returns null for phone numbers.
     */
    fun header(sender: String?): String? {
        if (sender == null) return null
        val s = sender.trim().uppercase()
        val dlt = Regex("^[A-Z]{2}-([A-Z0-9]{4,8})(?:-[A-Z])?$").matchEntire(s)
        if (dlt != null) return dlt.groupValues[1]
        return if (Regex("^[A-Z]{6}$").matches(s)) s else null
    }

    /** True when the DLT suffix marks the SMS as promotional ("-P"). */
    fun isPromotionalSender(sender: String?): Boolean = sender?.trim()?.uppercase()?.endsWith("-P") == true

    fun institution(sender: String?): Institution? {
        if (sender == null) return null
        notificationPackages[sender]?.let { return it }
        val h = header(sender) ?: return null
        headers[h]?.let { return it }
        // Tolerate variants like HDFCBK1 or partial matches.
        return headers.entries.firstOrNull { (k, _) -> h.startsWith(k.take(5)) }?.value
    }

    fun isKnown(sender: String?): Boolean = institution(sender) != null
}
