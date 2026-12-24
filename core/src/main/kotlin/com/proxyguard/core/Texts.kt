package com.proxyguard.core

/** Plain-language wording for every outcome, in both languages. */
data class Finding(val title: String, val meaning: String, val fix: String)

object Texts {
    private class T(val en: Finding, val ar: Finding)

    private val names = mapOf(
        Ids.LEAK_V4 to ("IPv4 address" to "عنوان IPv4"),
        Ids.LEAK_V6 to ("IPv6 address" to "عنوان IPv6"),
        Ids.LEAK_ROUTES to ("Traffic covered by the VPN" to "الحركة التي يغطيها VPN"),
        Ids.LEAK_DNS to ("DNS lookups" to "طلبات DNS"),
        Ids.LEAK_DNS_CONFIG to ("VPN DNS setting" to "إعداد DNS في VPN"),
        Ids.LEAK_WEBRTC to ("WebRTC in web pages" to "WebRTC في صفحات الويب"),
        Ids.LEAK_UDP to ("UDP traffic" to "حركة UDP"),
        Ids.LEAK_BYPASS to ("Going around the connection" to "الالتفاف على الاتصال"),
        Ids.LEAK_DROP to ("When the VPN drops" to "عند انقطاع VPN"),
        Ids.INT_TLS to ("Website certificates" to "شهادات المواقع"),
        Ids.INT_CONTENT to ("Changed pages" to "تغيير الصفحات"),
        Ids.INT_DOWNGRADE to ("Switch to HTTPS" to "التحويل إلى HTTPS"),
        Ids.PRIV_HEADERS to ("Headers added to requests" to "ترويسات مضافة إلى الطلبات"),
        Ids.PRIV_LOCAL to ("Local address in web pages" to "العنوان المحلي في صفحات الويب"),
        Ids.PRIV_BANNER to ("Proxy software version" to "إصدار برنامج البروكسي"),
        Ids.ENC_LINK to ("Encryption" to "التشفير"),
        Ids.ENC_STRENGTH to ("Encryption strength" to "قوة التشفير"),
        Ids.AUTH_ANON to ("Use without a login" to "الاستخدام دون تسجيل دخول"),
        Ids.AUTH_METHOD to ("Login type" to "نوع تسجيل الدخول"),
        Ids.AUTH_DUMMY to ("Made-up login" to "تسجيل دخول وهمي"),
        Ids.EXP_PRIVATE to ("Access to private addresses" to "الوصول إلى العناوين الخاصة"),
        Ids.EXP_PORTS to ("Allowed ports" to "المنافذ المسموح بها"),
    )

    fun name(checkId: String, lang: Lang): String = names.getValue(checkId).let { if (lang == Lang.AR) it.second else it.first }

    private val table = HashMap<String, T>()
    private fun t(key: String, en: String, enM: String, enF: String, ar: String, arM: String, arF: String) {
        table[key] = T(Finding(en, enM, enF), Finding(ar, arM, arF))
    }
    /** Reasons a check did not run. The title is the name of the check. */
    private fun reason(code: String, en: String, enF: String, ar: String, arF: String) = t("*.$code", "", en, enF, "", ar, arF)

    init {
        t("leak.ipv4.hidden", "Your IPv4 address is hidden", "Websites see a different IPv4 address from your normal one.", "",
            "عنوان IPv4 مخفي", "ترى المواقع عنوان IPv4 مختلفًا عن عنوانك المعتاد.", "")
        t("leak.ipv4.exposed", "Websites can see your real IPv4 address", "The address websites see is the same as your normal address, so this connection does not hide you.",
            "In your VPN app, turn off split tunnelling and any \"direct\" routing rules, then reconnect. For a proxy, use a server outside your own network.",
            "يمكن للمواقع رؤية عنوان IPv4 الحقيقي", "العنوان الذي تراه المواقع هو عنوانك المعتاد نفسه، أي أن هذا الاتصال لا يخفيك.",
            "في تطبيق VPN أوقف تقسيم النفق وأي قواعد توجيه «مباشر» ثم أعد الاتصال. وفي حالة البروكسي استخدم خادمًا خارج شبكتك.")
        t("leak.ipv6.none", "No IPv6 address is exposed", "Websites cannot reach you over IPv6 on this connection, so there is nothing to leak.", "",
            "لا يوجد عنوان IPv6 مكشوف", "لا يمكن للمواقع الوصول إليك عبر IPv6 في هذا الاتصال، فلا شيء يتسرب.", "")
        t("leak.ipv6.hidden", "Your IPv6 address is hidden", "Websites see the VPN's IPv6 address, not yours.", "",
            "عنوان IPv6 مخفي", "ترى المواقع عنوان IPv6 الخاص بالـ VPN وليس عنوانك.", "")
        t("leak.ipv6.exposed", "Websites can see your real IPv6 address", "IPv6 traffic goes around the VPN. Sites that use IPv6 can still tell which network you are on.",
            "In your VPN app, turn on IPv6 or IPv6 leak protection, then reconnect. If you run the server, send all IPv6 through it. For WireGuard:\nAllowedIPs = 0.0.0.0/0, ::/0",
            "يمكن للمواقع رؤية عنوان IPv6 الحقيقي", "تمر حركة IPv6 خارج VPN، فتستطيع المواقع التي تستخدم IPv6 معرفة شبكتك.",
            "في تطبيق VPN فعّل IPv6 أو الحماية من تسرب IPv6 ثم أعد الاتصال. وإذا كنت تدير الخادم فمرّر كل IPv6 عبره. في WireGuard:\nAllowedIPs = 0.0.0.0/0, ::/0")
        t("leak.routes.full", "All IPv4 traffic is sent to the VPN", "Android routes every IPv4 address into the VPN.", "",
            "كل حركة IPv4 تمر عبر VPN", "يوجّه أندرويد جميع عناوين IPv4 إلى VPN.", "")
        t("leak.routes.split", "Only part of your traffic uses the VPN", "The VPN covers some addresses only. Everything else leaves through your normal network.",
            "If you did not choose this, turn off split tunnelling, or route all addresses. For WireGuard:\nAllowedIPs = 0.0.0.0/0, ::/0",
            "جزء من حركتك فقط يستخدم VPN", "يغطي VPN بعض العناوين فقط، والباقي يخرج عبر شبكتك العادية.",
            "إذا لم تختر ذلك بنفسك فأوقف تقسيم النفق أو وجّه جميع العناوين. في WireGuard:\nAllowedIPs = 0.0.0.0/0, ::/0")
        t("leak.dns.vpn", "DNS lookups go through the VPN server", "The names of the sites you open are looked up by the VPN's own server.", "",
            "طلبات DNS تمر عبر خادم VPN", "يتولى خادم VPN نفسه البحث عن أسماء المواقع التي تفتحها.", "")
        t("leak.dns.proxy_resolves", "The proxy looks up website names", "Browsers hand the site name to the proxy, so your own network does not see the lookup.", "",
            "البروكسي يبحث عن أسماء المواقع", "تسلّم المتصفحات اسم الموقع إلى البروكسي، فلا ترى شبكتك طلب البحث.", "")
        t("leak.dns.exposed", "Your DNS lookups leak", "The same DNS server handles your lookups with and without the VPN, so its operator can see the names of the sites you open.",
            "Set a DNS server inside your VPN app that is reached through the tunnel, and turn on DNS leak protection if it is offered.",
            "طلبات DNS تتسرب", "يعالج خادم DNS نفسه طلباتك مع VPN وبدونه، فيستطيع مشغّله رؤية أسماء المواقع التي تفتحها.",
            "حدّد في تطبيق VPN خادم DNS يُستخدم عبر النفق، وفعّل الحماية من تسرب DNS إن وُجدت.")
        t("leak.dns.third_party", "Your DNS is run by a third party", "Lookups are answered by a server that is neither your network's nor on the VPN's address. That company can see the names of the sites you open. Many VPNs do this on purpose.",
            "If you do not want this, choose the VPN provider's own DNS server in the VPN app.",
            "خادم DNS تابع لجهة خارجية", "يجيب عن الطلبات خادم ليس تابعًا لشبكتك ولا يقع على عنوان VPN، وتستطيع هذه الجهة رؤية أسماء المواقع. كثير من خدمات VPN تفعل ذلك عن قصد.",
            "إن لم ترغب بذلك فاختر خادم DNS الخاص بمزود VPN من داخل التطبيق.")
        t("leak.dns_config.own", "The VPN sets its own DNS server", "Android uses the DNS server chosen by the VPN.", "",
            "يحدد VPN خادم DNS خاصًا به", "يستخدم أندرويد خادم DNS الذي اختاره VPN.", "")
        t("leak.dns_config.shared", "The VPN uses your network's DNS server", "The VPN and your normal network are set to the same DNS server.",
            "Set a different DNS server in the VPN app or config, for example the VPN server's own address.",
            "يستخدم VPN خادم DNS الخاص بشبكتك", "ضُبط VPN وشبكتك العادية على خادم DNS نفسه.", "حدّد خادم DNS مختلفًا في تطبيق VPN أو ملف الإعداد، مثل عنوان خادم VPN نفسه.")
        t("leak.dns_config.missing", "The VPN sets no DNS server", "Android may fall back to your normal network's DNS server.", "Add a DNS server in the VPN app or config.",
            "لا يحدد VPN خادم DNS", "قد يعود أندرويد إلى خادم DNS الخاص بشبكتك العادية.", "أضف خادم DNS في تطبيق VPN أو ملف الإعداد.")
        t("leak.webrtc.hidden", "Web pages cannot read your real address", "WebRTC shows only the address of your VPN or proxy.", "",
            "لا تستطيع صفحات الويب قراءة عنوانك الحقيقي", "لا يُظهر WebRTC سوى عنوان VPN أو البروكسي.", "")
        t("leak.webrtc.none", "WebRTC shows no public address", "A web page could not learn any public address this way.", "",
            "لا يُظهر WebRTC أي عنوان عام", "لم تتمكن صفحة الويب من معرفة أي عنوان عام بهذه الطريقة.", "")
        t("leak.webrtc.exposed", "Web pages can read your real address", "A page can use WebRTC, the browser feature for calls, to find your real address.",
            "Use a VPN that carries UDP and IPv6. With a plain proxy, turn off WebRTC in the browser if it allows that, or use a VPN instead.",
            "تستطيع صفحات الويب قراءة عنوانك الحقيقي", "يمكن لأي صفحة استخدام WebRTC، وهي ميزة المكالمات في المتصفح، لمعرفة عنوانك الحقيقي.",
            "استخدم VPN ينقل UDP و IPv6. ومع البروكسي العادي عطّل WebRTC في المتصفح إن أمكن، أو استخدم VPN بدلًا منه.")
        t("leak.udp.same", "UDP traffic uses the VPN", "Calls, games and other UDP traffic do not show your real address.", "",
            "حركة UDP تستخدم VPN", "المكالمات والألعاب وغيرها من حركة UDP لا تُظهر عنوانك الحقيقي.", "")
        t("leak.udp.exposed", "UDP traffic goes around the VPN", "Calls, games and some web traffic leave through your normal network and show your real address.",
            "Turn on UDP support in your VPN app, or block UDP if the server cannot carry it.",
            "حركة UDP تمر خارج VPN", "تخرج المكالمات والألعاب وبعض حركة الويب عبر شبكتك العادية وتُظهر عنوانك الحقيقي.", "فعّل دعم UDP في تطبيق VPN، أو احظر UDP إن كان الخادم لا ينقله.")
        t("leak.udp.not_proxied", "Calls and games do not use the proxy", "An HTTP proxy cannot carry UDP. Apps that use it connect directly and show your real address.",
            "Use a VPN if you need every app covered.",
            "المكالمات والألعاب لا تستخدم البروكسي", "لا ينقل بروكسي HTTP حركة UDP، فتتصل التطبيقات التي تستخدمها مباشرة ويظهر عنوانك الحقيقي.", "استخدم VPN إذا أردت تغطية جميع التطبيقات.")
        t("leak.udp.blocked", "", "No UDP answer came back. The connection may block UDP, which does not leak anything but can break calls.", "",
            "", "لم يصل أي رد عبر UDP. قد يحظر الاتصال UDP، وهذا لا يسبب تسربًا لكنه قد يعطّل المكالمات.", "")
        t("leak.bypass.blocked", "Apps cannot go around the VPN", "Android refused a direct connection outside the VPN.", "",
            "لا تستطيع التطبيقات الالتفاف على VPN", "رفض أندرويد إجراء اتصال مباشر خارج VPN.", "")
        t("leak.bypass.possible", "Apps can go around the VPN", "The VPN lets apps choose to connect directly, and a direct test connection worked. Such an app shows your real address.",
            "In Android Settings, open your VPN's options and turn on \"Block connections without VPN\". Some VPN apps also have a kill switch or a bypass setting.",
            "تستطيع التطبيقات الالتفاف على VPN", "يسمح VPN للتطبيقات بالاتصال المباشر، وقد نجح اتصال تجريبي مباشر. أي تطبيق يفعل ذلك يُظهر عنوانك الحقيقي.",
            "من إعدادات أندرويد افتح خيارات VPN وفعّل «حظر الاتصالات بدون VPN». بعض التطبيقات فيها أيضًا مفتاح إيقاف أو خيار للالتفاف.")
        t("leak.bypass.app_choice", "Apps may ignore the proxy", "A Wi-Fi proxy is only a suggestion. Browsers follow it, but any app may connect directly and show your real address.",
            "Use a VPN if you need every app covered.",
            "قد تتجاهل التطبيقات البروكسي", "بروكسي Wi-Fi مجرد اقتراح: تلتزم به المتصفحات، لكن أي تطبيق قد يتصل مباشرة ويُظهر عنوانك الحقيقي.", "استخدم VPN إذا أردت تغطية جميع التطبيقات.")
        t("leak.bypass.no_other_network", "", "Android did not show another network to test with.", "", "", "لم يُظهر أندرويد شبكة أخرى لإجراء الاختبار.", "")
        t("leak.drop.manual", "", "Testing this would cut your connection, so the app does not do it for you.",
            "Turn on \"Always-on VPN\" and \"Block connections without VPN\" in Android Settings. Then switch the VPN off for a moment: web pages should stop loading.",
            "", "اختبار ذلك يقطع اتصالك، لذلك لا يجريه التطبيق تلقائيًا.",
            "فعّل «VPN دائم التشغيل» و«حظر الاتصالات بدون VPN» من إعدادات أندرويد، ثم أوقف VPN للحظة: يجب أن تتوقف الصفحات عن التحميل.")

        t("integrity.tls.genuine", "Website certificates are genuine", "Secure sites showed certificates that Android trusts, so nobody is reading that traffic.", "",
            "شهادات المواقع أصلية", "عرضت المواقع الآمنة شهادات يثق بها أندرويد، أي أن أحدًا لا يقرأ تلك الحركة.", "")
        t("integrity.tls.intercepted", "Someone is intercepting secure traffic", "Several secure sites showed certificates Android does not trust. The VPN, the proxy or the network may be reading your HTTPS traffic.",
            "Disconnect now and do not log in anywhere. If this is a work proxy, ask whether it inspects HTTPS. On Squid this is the ssl_bump setting.",
            "هناك من يعترض الحركة الآمنة", "عرضت عدة مواقع آمنة شهادات لا يثق بها أندرويد. قد يكون VPN أو البروكسي أو الشبكة يقرأ حركة HTTPS.",
            "اقطع الاتصال الآن ولا تسجّل الدخول إلى أي حساب. إن كان البروكسي تابعًا للعمل فاسأل إن كان يفحص HTTPS. في Squid هذا هو إعداد ssl_bump.")
        t("integrity.tls.one_rejected", "One website certificate was rejected", "One of the test sites showed a certificate Android does not trust. The others were fine or did not answer.", "Test again. If it repeats, try another network and compare.",
            "رُفضت شهادة موقع واحد", "عرض أحد مواقع الاختبار شهادة لا يثق بها أندرويد، أما البقية فسليمة أو لم تُجب.", "أعد الفحص. وإذا تكرر ذلك فجرّب شبكة أخرى وقارن.")
        t("integrity.tls.clock", "", "Certificates look out of date, which usually means the phone's date is wrong.", "Turn on automatic date and time, then test again.",
            "", "تبدو الشهادات خارج مدة صلاحيتها، وغالبًا ما يعني ذلك أن تاريخ الهاتف خاطئ.", "فعّل التاريخ والوقت التلقائيين ثم أعد الفحص.")
        t("integrity.content.same", "Pages arrive unchanged", "Two known test pages arrived exactly as they were sent.", "",
            "تصل الصفحات دون تغيير", "وصلت صفحتا اختبار معروفتان كما أُرسلتا تمامًا.", "")
        t("integrity.content.changed", "Pages are changed on the way", "A known test page arrived with different content. Something on this connection edits unencrypted pages, or a sign-in page is in the way.",
            "If your Wi-Fi has a sign-in page, sign in and test again. Otherwise stop using this VPN or proxy.",
            "تُغيَّر الصفحات في الطريق", "وصلت صفحة اختبار معروفة بمحتوى مختلف. هناك ما يعدّل الصفحات غير المشفرة في هذا الاتصال، أو توجد صفحة تسجيل دخول للشبكة.",
            "إن كانت لشبكة Wi-Fi صفحة تسجيل دخول فسجّل ثم أعد الفحص. وإلا فتوقف عن استخدام هذا الـ VPN أو البروكسي.")
        t("integrity.downgrade.upgraded", "Sites can switch you to HTTPS", "A site that moves visitors to its secure version did so normally.", "",
            "تستطيع المواقع نقلك إلى HTTPS", "نقلك موقع إلى نسخته الآمنة كالمعتاد.", "")
        t("integrity.downgrade.stripped", "The switch to HTTPS was removed", "A site that always moves visitors to HTTPS did not. Something may be keeping you on the unencrypted version.",
            "Stop using this connection for logins. Turn on \"Always use secure connections\" in your browser.",
            "أُزيل التحويل إلى HTTPS", "موقع ينقل زواره دائمًا إلى HTTPS لم يفعل ذلك. قد يكون هناك ما يبقيك على النسخة غير المشفرة.",
            "لا تستخدم هذا الاتصال لتسجيل الدخول، وفعّل «استخدام الاتصالات الآمنة دائمًا» في المتصفح.")

        t("privacy.headers.clean", "No tracking headers are added", "Requests arrive without extra lines that point to you or to a proxy.", "",
            "لا تُضاف ترويسات تكشفك", "تصل الطلبات دون أسطر إضافية تشير إليك أو إلى بروكسي.", "")
        t("privacy.headers.added", "Requests show that you use a proxy", "Extra headers are added to unencrypted requests, so sites can tell a proxy is in use.",
            "On Squid, set:\nvia off\nforwarded_for delete",
            "تكشف الطلبات أنك تستخدم بروكسي", "تُضاف ترويسات إلى الطلبات غير المشفرة، فتعرف المواقع أن هناك بروكسي.", "في Squid اضبط:\nvia off\nforwarded_for delete")
        t("privacy.headers.real_address", "Your real address is passed to websites", "Unencrypted requests carry a header that contains your real address.",
            "On Squid, set:\nvia off\nforwarded_for delete",
            "يُمرَّر عنوانك الحقيقي إلى المواقع", "تحمل الطلبات غير المشفرة ترويسة فيها عنوانك الحقيقي.", "في Squid اضبط:\nvia off\nforwarded_for delete")
        t("privacy.local_address.hidden", "Web pages cannot see your local address", "The browser hides the address your phone has on the local network.", "",
            "لا ترى صفحات الويب عنوانك المحلي", "يخفي المتصفح عنوان هاتفك داخل الشبكة المحلية.", "")
        t("privacy.local_address.shown", "Web pages can see your local address", "A page can read the address your phone has inside the VPN or local network. It helps sites recognise you, but does not show where you are.",
            "Keep Chrome and Android System WebView up to date.",
            "ترى صفحات الويب عنوانك المحلي", "يمكن للصفحة قراءة عنوان هاتفك داخل VPN أو الشبكة المحلية. يساعد ذلك على تمييزك لكنه لا يكشف مكانك.", "حدّث Chrome و Android System WebView.")
        t("privacy.banner.hidden", "The proxy does not show its version", "Its answers do not reveal a version number.", "",
            "لا يُظهر البروكسي إصداره", "لا تكشف ردوده رقم إصدار.", "")
        t("privacy.banner.version", "The proxy shows its software version", "Attackers can use the version to look for known weaknesses.", "On Squid, set:\nhttpd_suppress_version_string on\nThen keep Squid updated.",
            "يُظهر البروكسي إصدار برنامجه", "يمكن للمهاجمين استخدام رقم الإصدار للبحث عن ثغرات معروفة.", "في Squid اضبط:\nhttpd_suppress_version_string on\nثم حافظ على تحديث Squid.")

        t("encryption.link.none", "Traffic to the proxy is not encrypted", "Android talks to a Wi-Fi proxy in plain text. Others on the network can see which sites you open, and all content of sites without HTTPS.",
            "Use a VPN instead, or run the proxy behind TLS and use an app that supports HTTPS proxies.",
            "الحركة إلى البروكسي غير مشفرة", "يتحدث أندرويد مع بروكسي Wi-Fi بنص واضح، فيستطيع الآخرون على الشبكة رؤية المواقع التي تفتحها ومحتوى المواقع التي لا تستخدم HTTPS كاملًا.",
            "استخدم VPN بدلًا منه، أو شغّل البروكسي خلف TLS مع تطبيق يدعم بروكسي HTTPS.")
        t("auth.anonymous.required", "The proxy refuses strangers", "A request without a login was refused.", "", "يرفض البروكسي الغرباء", "رُفض طلب دون تسجيل دخول.", "")
        t("auth.anonymous.open", "The proxy works without a login", "It carried a request from this phone without asking who you are. Unless it only allows your address, anyone on the internet can use it, and their actions will look like yours.",
            "Require a login or allow only known addresses. On Squid, end the rules with:\nhttp_access deny all",
            "يعمل البروكسي دون تسجيل دخول", "نقل طلبًا من هذا الهاتف دون أن يسأل عن هويتك. ما لم يكن يسمح لعنوانك فقط، يستطيع أي شخص على الإنترنت استخدامه وستبدو أفعاله كأنها أفعالك.",
            "اطلب تسجيل الدخول أو اسمح لعناوين معروفة فقط. في Squid اجعل آخر قاعدة:\nhttp_access deny all")
        t("auth.anonymous.open_local", "Anyone on your network can use the proxy", "The proxy has a local address and asks for no login. That is common at home or work, but guests can use it too.",
            "Require a login, or allow only the devices that need it.",
            "يستطيع أي شخص على شبكتك استخدام البروكسي", "للبروكسي عنوان محلي ولا يطلب تسجيل دخول. هذا شائع في المنزل أو العمل، لكن الضيوف يستطيعون استخدامه أيضًا.", "اطلب تسجيل الدخول أو اسمح للأجهزة التي تحتاجه فقط.")
        t("auth.method.basic", "The proxy login can be read on the network", "The proxy accepts Basic logins without encryption. Anyone on the way can copy the username and password.",
            "Do not type a login for this proxy on shared Wi-Fi. Run the proxy behind TLS, or use a VPN.",
            "يمكن قراءة تسجيل دخول البروكسي على الشبكة", "يقبل البروكسي تسجيل Basic دون تشفير، فيستطيع أي شخص في الطريق نسخ اسم المستخدم وكلمة المرور.", "لا تكتب بيانات هذا البروكسي على شبكة Wi-Fi مشتركة. شغّله خلف TLS أو استخدم VPN.")
        t("auth.method.digest", "The proxy uses an old login type", "Digest does not send the password itself, but a recorded login can be attacked offline.", "Run the proxy behind TLS, or use a VPN.",
            "يستخدم البروكسي نوع تسجيل قديمًا", "لا يرسل Digest كلمة المرور نفسها، لكن يمكن مهاجمة تسجيل دخول مسجَّل لاحقًا.", "شغّل البروكسي خلف TLS أو استخدم VPN.")
        t("auth.method.ntlm", "The proxy uses NTLM logins", "NTLM is outdated, and a recorded login can be attacked offline.", "Move to Kerberos (Negotiate) and turn NTLM off.",
            "يستخدم البروكسي تسجيل NTLM", "NTLM قديم، ويمكن مهاجمة تسجيل دخول مسجَّل لاحقًا.", "انتقل إلى Kerberos (Negotiate) وأوقف NTLM.")
        t("auth.method.negotiate", "The proxy uses a strong login type", "Negotiate does not send the password over the network.", "", "يستخدم البروكسي نوع تسجيل قويًا", "لا يرسل Negotiate كلمة المرور عبر الشبكة.", "")
        t("auth.dummy.refused", "Made-up logins are refused", "One random login was tried and rejected.", "", "تُرفض بيانات الدخول الوهمية", "جُرّب تسجيل دخول عشوائي واحد ورُفض.", "")
        t("auth.dummy.accepted", "The proxy accepts any login", "A random username and password worked, so the login protects nothing.", "Fix the proxy's password check, then test again.",
            "يقبل البروكسي أي بيانات دخول", "نجح اسم مستخدم وكلمة مرور عشوائيان، أي أن تسجيل الدخول لا يحمي شيئًا.", "أصلح التحقق من كلمة المرور في البروكسي ثم أعد الفحص.")
        t("auth.dummy.only_basic", "", "The proxy does not offer the simple login type this check uses.", "", "", "لا يوفر البروكسي نوع التسجيل البسيط الذي يستخدمه هذا الفحص.", "")
        t("exposure.private.blocked", "Private addresses are blocked", "The proxy refused to connect to itself and to internal addresses.", "", "العناوين الخاصة محظورة", "رفض البروكسي الاتصال بنفسه وبالعناوين الداخلية.", "")
        t("exposure.private.reachable", "The proxy opens internal addresses", "Someone using the proxy can reach devices behind it that should be private.",
            "On Squid, add above the allow rules:\nhttp_access deny to_localhost\nhttp_access deny to_linklocal\nThen deny your internal ranges too.",
            "يفتح البروكسي عناوين داخلية", "يستطيع مستخدم البروكسي الوصول إلى أجهزة خلفه يفترض أن تكون خاصة.",
            "في Squid أضف قبل قواعد السماح:\nhttp_access deny to_localhost\nhttp_access deny to_linklocal\nثم امنع نطاقاتك الداخلية أيضًا.")
        t("exposure.private.not_filtered", "The proxy tries internal addresses", "It did not refuse by rule. The internal addresses tested did not answer, but others might.",
            "On Squid, add above the allow rules:\nhttp_access deny to_localhost\nhttp_access deny to_linklocal",
            "يحاول البروكسي الاتصال بعناوين داخلية", "لم يرفض وفق قاعدة. لم تُجب العناوين المختبَرة لكن غيرها قد يجيب.", "في Squid أضف قبل قواعد السماح:\nhttp_access deny to_localhost\nhttp_access deny to_linklocal")
        t("exposure.ports.limited", "Unusual ports are blocked", "The proxy refused a connection to a port outside normal web use.", "", "المنافذ غير المعتادة محظورة", "رفض البروكسي اتصالًا بمنفذ خارج استخدام الويب المعتاد.", "")
        t("exposure.ports.open", "The proxy connects to any port", "It can be used to reach services other than websites, such as mail servers.", "On Squid, set:\nhttp_access deny CONNECT !SSL_ports",
            "يتصل البروكسي بأي منفذ", "يمكن استخدامه للوصول إلى خدمات غير المواقع، مثل خوادم البريد.", "في Squid اضبط:\nhttp_access deny CONNECT !SSL_ports")

        reason("no_answer", "The test server did not answer, so nothing can be said either way.", "Check that web pages load, then test again.",
            "لم يُجب خادم الاختبار، فلا يمكن الحكم.", "تأكد من أن الصفحات تعمل ثم أعد الفحص.")
        reason("no_baseline", "The app does not know your normal address, so it cannot tell whether it is hidden.",
            "Turn the VPN off, open ProxyGuard, tap \"Record my normal address\", turn the VPN back on and test again.",
            "لا يعرف التطبيق عنوانك المعتاد، فلا يستطيع معرفة ما إذا كان مخفيًا.", "أوقف VPN وافتح ProxyGuard واضغط «سجّل عنواني المعتاد»، ثم شغّل VPN وأعد الفحص.")
        reason("external_off", "Outside test servers are turned off in Settings.", "Turn on outside checks in Settings, then test again.",
            "خوادم الاختبار الخارجية متوقفة في الإعدادات.", "فعّل الفحوص الخارجية في الإعدادات ثم أعد الفحص.")
        reason("proxy_login", "The proxy asks for a login. This app never asks for yours, so it cannot test past that point.", "",
            "يطلب البروكسي تسجيل الدخول. هذا التطبيق لا يطلب بياناتك أبدًا، فلا يستطيع الفحص بعد هذه النقطة.", "")
        reason("vpn_private", "Android does not let one app see how another app's VPN is encrypted or how it logs in.", "Ask your provider which protocol it uses. WireGuard, and OpenVPN with AES-GCM, are good choices.",
            "لا يسمح أندرويد لتطبيق بمعرفة كيفية تشفير VPN في تطبيق آخر أو طريقة تسجيله.", "اسأل مزودك عن البروتوكول المستخدم. WireGuard و OpenVPN مع AES-GCM خياران جيدان.")
        reason("no_webview", "The web page test could not run on this phone.", "Update Android System WebView, then test again.",
            "تعذر تشغيل اختبار صفحة الويب على هذا الهاتف.", "حدّث Android System WebView ثم أعد الفحص.")
        reason("needs_permission", "This probe runs only when you confirm that you own the proxy or may test it.", "Tick the permission box before the test if it applies to you.",
            "لا يعمل هذا الفحص إلا إذا أكدت أنك تملك البروكسي أو يحق لك فحصه.", "ضع علامة على مربع الإذن قبل الفحص إن كان ينطبق عليك.")
    }

    fun find(checkId: String, code: String, lang: Lang): Finding? {
        val own = table["$checkId.$code"] ?: table["*.$code"] ?: return null
        val f = if (lang == Lang.AR) own.ar else own.en
        return if (f.title.isEmpty()) f.copy(title = name(checkId, lang)) else f
    }

    fun of(r: CheckResult, lang: Lang): Finding = find(r.checkId, r.code, lang) ?: Finding(name(r.checkId, lang), "", "")

    fun category(c: Category, l: Lang) = when (c) {
        Category.LEAKS -> if (l == Lang.AR) "التسريبات" else "Leaks"
        Category.INTEGRITY -> if (l == Lang.AR) "سلامة البيانات" else "Integrity"
        Category.PRIVACY -> if (l == Lang.AR) "الخصوصية" else "Privacy"
        Category.ENCRYPTION -> if (l == Lang.AR) "التشفير" else "Encryption"
        Category.AUTHENTICATION -> if (l == Lang.AR) "المصادقة" else "Authentication"
        Category.EXPOSURE -> if (l == Lang.AR) "انكشاف الخادم" else "Exposure"
    }
    fun grade(g: Grade, l: Lang) = when (g) {
        Grade.EXCELLENT -> if (l == Lang.AR) "ممتاز" else "Excellent"
        Grade.GOOD -> if (l == Lang.AR) "جيد" else "Good"
        Grade.WEAK -> if (l == Lang.AR) "ضعيف" else "Weak"
        Grade.POOR -> if (l == Lang.AR) "سيئ" else "Poor"
        Grade.DANGEROUS -> if (l == Lang.AR) "خطير" else "Dangerous"
    }
    fun severity(s: Severity, l: Lang) = when (s) {
        Severity.CRITICAL -> if (l == Lang.AR) "حرج" else "Critical"
        Severity.HIGH -> if (l == Lang.AR) "مرتفع" else "High"
        Severity.MEDIUM -> if (l == Lang.AR) "متوسط" else "Medium"
        Severity.LOW -> if (l == Lang.AR) "منخفض" else "Low"
    }
    fun status(s: Status, l: Lang) = when (s) {
        Status.PASS -> if (l == Lang.AR) "ناجح" else "Passed"
        Status.WARNING -> if (l == Lang.AR) "تحذير" else "Warning"
        Status.FAIL -> if (l == Lang.AR) "فشل" else "Failed"
        Status.NOT_TESTED -> if (l == Lang.AR) "لم يُختبر" else "Not tested"
        Status.NOT_APPLICABLE -> if (l == Lang.AR) "لا ينطبق" else "Not applicable"
    }
    fun cap(c: Cap, l: Lang) = when (c) {
        Cap.REAL_IP_OR_DNS_LEAK -> if (l == Lang.AR) "تسرب العنوان الحقيقي أو DNS" else "Real IP or DNS leak"
        Cap.TLS_INTERCEPTION -> if (l == Lang.AR) "اعتراض TLS" else "TLS interception"
        Cap.NO_ENCRYPTION -> if (l == Lang.AR) "لا يوجد تشفير" else "No encryption"
        Cap.CREDENTIALS_READABLE -> if (l == Lang.AR) "كلمة المرور قابلة للقراءة" else "Password readable in transit"
        Cap.OPEN_PROXY -> if (l == Lang.AR) "بروكسي مفتوح" else "Open proxy"
    }
    fun cannotVerify(l: Lang) = if (l == Lang.AR)
        "ما لا يمكن التحقق منه من الهاتف: ما إذا كان المزود يحتفظ بالسجلات، أو كان صادقًا، أو كان خادمه مخترقًا."
    else "Cannot be checked from a phone: whether the provider keeps logs, is honest, or has a compromised server."

    fun phone(i: PhoneIssue, l: Lang): Finding = when (i.id) {
        "user_ca" -> if (i.ok == true) pick(l, Finding("No extra certificates installed", "", ""), Finding("لا توجد شهادات مضافة", "", ""))
            else pick(l, Finding("Extra certificates are installed on this phone", "Someone with the matching key could read the traffic of apps that trust them.", "Settings > Security > Encryption and credentials > Trusted credentials > User. Remove any you do not recognise."),
                Finding("توجد شهادات مضافة على هذا الهاتف", "من يملك المفتاح المطابق قد يقرأ حركة التطبيقات التي تثق بها.", "الإعدادات > الأمان > التشفير وبيانات الاعتماد > بيانات الاعتماد الموثوقة > المستخدم. احذف ما لا تعرفه."))
        "private_dns" -> if (i.ok == true) pick(l, Finding("Private DNS is on", "", ""), Finding("DNS الخاص مفعّل", "", ""))
            else pick(l, Finding("Private DNS is not in use", "Lookups on this connection are not separately encrypted. Inside a VPN tunnel they are still protected up to the VPN server.", ""),
                Finding("DNS الخاص غير مستخدم", "طلبات DNS في هذا الاتصال غير مشفرة بشكل منفصل، لكنها محمية داخل نفق VPN حتى الخادم.", ""))
        else -> pick(l, Finding("Check \"Always-on VPN\"", "Android does not let this app read this setting. When it is off, traffic can leave without the VPN while it reconnects.", "Settings > Network > VPN > gear icon. Turn on \"Always-on VPN\" and \"Block connections without VPN\"."),
            Finding("تحقق من «VPN دائم التشغيل»", "لا يسمح أندرويد لهذا التطبيق بقراءة هذا الإعداد. عند إيقافه قد تخرج الحركة دون VPN أثناء إعادة الاتصال.", "الإعدادات > الشبكة > VPN > رمز الترس. فعّل «VPN دائم التشغيل» و«حظر الاتصالات بدون VPN»."))
    }
    private fun pick(l: Lang, en: Finding, ar: Finding) = if (l == Lang.AR) ar else en
}
