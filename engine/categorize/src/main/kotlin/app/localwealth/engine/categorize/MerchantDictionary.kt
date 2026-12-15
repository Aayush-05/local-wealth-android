package app.localwealth.engine.categorize

/**
 * Well-known merchants with a display name and a category path ("Parent/Child").
 * Matching is by key prefix so "swiggyinstamart" and "swiggy" both work, longest key first.
 */
object MerchantDictionary {
    data class Entry(val name: String, val category: String)

    private val entries: Map<String, Entry> = buildMap {
        fun m(category: String, vararg names: String) = names.forEach { n ->
            put(n.lowercase().replace(Regex("[^a-z0-9]"), ""), Entry(n, category))
        }
        m("Food & Dining/Food Delivery", "Swiggy", "Zomato", "EatSure", "Box8", "Faasos", "Dominos", "Pizza Hut", "McDonalds", "KFC", "Burger King", "Subway")
        m("Food & Dining/Groceries", "Swiggy Instamart", "Instamart", "Blinkit", "Zepto", "BigBasket", "BB Daily", "DMart", "Reliance Fresh", "JioMart", "More Retail", "Spencers", "Nature's Basket", "Country Delight", "Milkbasket", "Licious", "FreshToHome")
        m("Food & Dining/Cafes", "Starbucks", "Chai Point", "Third Wave Coffee", "Blue Tokai", "Cafe Coffee Day", "CCD", "Chaayos", "Tim Hortons")
        m("Food & Dining/Restaurants", "Barbeque Nation", "Haldiram", "Social", "Theobroma")
        m("Transport/Cabs & Autos", "Uber", "Ola", "Rapido", "BluSmart", "Namma Yatri", "Meru")
        m("Transport/Fuel", "Indian Oil", "IOCL", "HPCL", "Hindustan Petroleum", "BPCL", "Bharat Petroleum", "Shell", "Nayara", "Jio-bp")
        m("Transport/Parking & Tolls", "FASTag", "NETC", "Park+")
        m("Transport/Public Transport", "Namma Metro", "BMRCL", "DMRC", "Delhi Metro", "Mumbai Metro", "BEST")
        m("Shopping/Online Shopping", "Amazon", "Flipkart", "Meesho", "Ajio", "Tata Cliq", "Snapdeal", "Nykaa", "FirstCry", "Shopsy")
        m("Shopping/Clothing", "Myntra", "Zara", "H&M", "Uniqlo", "Westside", "Pantaloons", "Max Fashion", "Lifestyle", "Decathlon")
        m("Shopping/Electronics", "Croma", "Reliance Digital", "Vijay Sales", "Apple", "Samsung", "OnePlus", "Xiaomi")
        m("Bills & Utilities/Mobile & Internet", "Airtel", "Jio", "Vodafone Idea", "Vi", "BSNL", "ACT Fibernet", "Hathway", "Excitel")
        m("Bills & Utilities/Electricity", "BESCOM", "Tata Power", "Adani Electricity", "MSEDCL", "BSES", "TNEB", "TANGEDCO", "CESC", "UPPCL", "TSSPDCL", "APSPDCL", "KSEB")
        m("Bills & Utilities/Gas & Water", "Indane", "HP Gas", "Bharat Gas", "Mahanagar Gas", "IGL", "BWSSB")
        m("Bills & Utilities/DTH & OTT", "Tata Play", "Dish TV", "Sun Direct")
        m("Entertainment/Subscriptions", "Netflix", "Spotify", "Hotstar", "Disney Hotstar", "JioHotstar", "JioCinema", "Prime Video", "YouTube Premium", "Google Play", "Apple Services", "SonyLIV", "Zee5", "Audible", "Kindle", "ChatGPT", "OpenAI", "Claude", "Anthropic", "Notion", "iCloud", "Google One")
        m("Entertainment/Movies & Events", "BookMyShow", "PVR", "INOX", "Cinepolis", "District", "Paytm Insider")
        m("Entertainment/Games", "Steam", "PlayStation", "Xbox", "Dream11", "MPL")
        m("Travel/Flights", "IndiGo", "Air India", "Akasa", "SpiceJet", "Vistara")
        m("Travel/Trains & Buses", "IRCTC", "RedBus", "AbhiBus", "Confirmtkt", "ixigo")
        m("Travel/Hotels", "OYO", "Airbnb", "Taj Hotels", "Marriott", "Treebo", "FabHotels")
        m("Travel", "MakeMyTrip", "Goibibo", "Cleartrip", "EaseMyTrip", "Yatra", "Booking.com", "Agoda")
        m("Health/Medicines", "PharmEasy", "1mg", "Tata 1mg", "Netmeds", "Apollo Pharmacy", "MedPlus", "Truemeds")
        m("Health/Doctor", "Practo", "Apollo Hospitals", "Manipal Hospitals", "Fortis", "Max Healthcare")
        m("Health/Fitness", "Cult.fit", "Cultfit", "Gold's Gym", "Anytime Fitness", "HealthifyMe")
        m("Education", "Byju's", "Unacademy", "Coursera", "Udemy", "upGrad", "Physics Wallah", "Vedantu")
        m("Personal Care", "Urban Company", "Lakme Salon", "Naturals", "Bodycraft")
        m("Insurance", "LIC", "HDFC Life", "ICICI Prudential", "SBI Life", "Star Health", "Niva Bupa", "Care Health", "Acko", "Digit Insurance", "PolicyBazaar", "Tata AIG")
        m("Investments/Stocks", "Zerodha", "Upstox", "Angel One", "Dhan", "ICICI Direct", "HDFC Securities")
        m("Investments/Mutual Funds & SIP", "Groww", "Kuvera", "Coin by Zerodha", "Paytm Money", "ET Money", "CAMS", "KFintech", "BSE StAR MF", "NSE MF", "Parag Parikh", "Mirae Asset", "Axis Mutual Fund", "SBI Mutual Fund", "HDFC Mutual Fund", "Nippon India")
        m("Investments/PPF / NPS / EPF", "NPS Trust", "Protean NPS", "EPFO")
        m("Investments/Gold", "SafeGold", "MMTC-PAMP", "Augmont", "Tanishq", "CaratLane")
        m("EMI & Loans", "Bajaj Finance", "Bajaj Finserv", "Home Credit", "Tata Capital", "HDB Financial", "Fullerton", "KreditBee", "MoneyView", "Navi", "Slice")
        m("Housing/Rent", "NoBroker", "NestAway", "Housing.com", "MagicBricks")
        m("Housing/Maintenance", "MyGate", "NoBrokerHood", "ApnaComplex", "ADDA")
        m("Taxes & Fees/Taxes", "Income Tax", "TIN NSDL", "GST", "e-Pay Tax")
    }

    /** Every built-in merchant, for the on-device embedding matcher's references. */
    fun all(): Collection<Entry> = entries.values.distinctBy { it.name }

    private val keysLongestFirst = entries.keys.sortedByDescending { it.length }

    fun lookup(rawOrClean: String): Entry? {
        val k = rawOrClean.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (k.length < 2) return null
        entries[k]?.let { return it }
        return keysLongestFirst.firstOrNull { key -> key.length >= 3 && (k.startsWith(key) || (key.length >= 5 && k.contains(key))) }
            ?.let(entries::get)
    }
}
