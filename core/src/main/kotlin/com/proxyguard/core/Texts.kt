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
        Ids.EXP_LOCAL to ("Proxy port on this phone" to "منفذ بروكسي على هذا الهاتف"),
        Ids.EXP_LAN to ("Access from the same Wi-Fi" to "الوصول من شبكة Wi-Fi نفسها"),
        Ids.EXP_SERVER to ("Open ports on the server" to "المنافذ المفتوحة على الخادم"),
        Ids.VIS_NETWORK to ("Address and provider" to "العنوان والمزود"),
        Ids.VIS_HOSTNAME to ("Host name" to "اسم المضيف"),
        Ids.VIS_BLACKLIST to ("Blacklists" to "القوائم السوداء"),
        Ids.VIS_TIMEZONE to ("Time zone" to "المنطقة الزمنية"),
        Ids.VIS_LANGUAGE to ("Language" to "اللغة"),
        Ids.VIS_DNS to ("DNS country" to "بلد خادم DNS"),
        Ids.VIS_LATENCY to ("Delay pattern" to "نمط التأخير"),
        Ids.VIS_QUIC to ("HTTP/3 support" to "دعم HTTP/3"),
        Ids.VIS_MTU to ("Packet size" to "حجم الحزم"),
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
        t("leak.udp.blocked", "", "No UDP answer came back. The connection may block UDP, which does not leak anything but can break calls.", "",
            "", "لم يصل أي رد عبر UDP. قد يحظر الاتصال UDP، وهذا لا يسبب تسربًا لكنه قد يعطّل المكالمات.", "")
        t("leak.bypass.blocked", "Apps cannot go around the VPN", "Android refused a direct connection outside the VPN.", "",
            "لا تستطيع التطبيقات الالتفاف على VPN", "رفض أندرويد إجراء اتصال مباشر خارج VPN.", "")
        t("leak.bypass.possible", "Apps can go around the VPN", "The VPN lets apps choose to connect directly, and a direct test connection worked. Such an app shows your real address.",
            "In Android Settings, open your VPN's options and turn on \"Block connections without VPN\". Some VPN apps also have a kill switch or a bypass setting.",
            "تستطيع التطبيقات الالتفاف على VPN", "يسمح VPN للتطبيقات بالاتصال المباشر، وقد نجح اتصال تجريبي مباشر. أي تطبيق يفعل ذلك يُظهر عنوانك الحقيقي.",
            "من إعدادات أندرويد افتح خيارات VPN وفعّل «حظر الاتصالات بدون VPN». بعض التطبيقات فيها أيضًا مفتاح إيقاف أو خيار للالتفاف.")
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
        reason("no_other_network", "Android did not show another network to test with.", "",
            "لم يُظهر أندرويد شبكة أخرى لإجراء الاختبار.", "")
        // Wording for a proxy run by an app. The engine picks the "_proxy" version when the user tests a proxy.
        t("leak.ipv4.exposed_proxy", "Websites can see your real IPv4 address", "The address websites see is the same as your normal address, so the proxy does not hide you.",
            "In your proxy app, check that it is connected and that its routing sends all sites through the proxy, not \"direct\". Then test again.",
            "يمكن للمواقع رؤية عنوان IPv4 الحقيقي", "العنوان الذي تراه المواقع هو عنوانك المعتاد نفسه، أي أن البروكسي لا يخفيك.", "تأكد في تطبيق البروكسي من أنه متصل وأن التوجيه يرسل كل المواقع عبر البروكسي وليس «مباشر»، ثم أعد الفحص.")
        t("leak.ipv6.hidden_proxy", "Your IPv6 address is hidden", "Websites see the proxy's IPv6 address, not yours.", "", "عنوان IPv6 مخفي", "ترى المواقع عنوان IPv6 الخاص بالبروكسي وليس عنوانك.", "")
        t("leak.ipv6.exposed_proxy", "Websites can see your real IPv6 address", "IPv6 traffic goes around the proxy. Sites that use IPv6 can still tell which network you are on.",
            "In your proxy app, turn on IPv6, or block it if the server has no IPv6 address. Then test again.",
            "يمكن للمواقع رؤية عنوان IPv6 الحقيقي", "تمر حركة IPv6 خارج البروكسي، فتستطيع المواقع التي تستخدم IPv6 معرفة شبكتك.", "فعّل IPv6 في تطبيق البروكسي، أو احظره إن لم يكن للخادم عنوان IPv6، ثم أعد الفحص.")
        t("leak.dns.vpn_proxy", "The proxy server looks up website names", "The names of the sites you open are looked up from the proxy server's own address.", "", "خادم البروكسي يبحث عن أسماء المواقع", "يجري البحث عن أسماء المواقع التي تفتحها من عنوان خادم البروكسي نفسه.", "")
        t("leak.dns.exposed_proxy", "Your DNS lookups leak", "The same DNS server handles your lookups with and without the proxy, so its operator can see the names of the sites you open.",
            "In your proxy app, turn on remote DNS (SOCKS5 calls it 5h), so the server does the lookups.",
            "طلبات DNS تتسرب", "يعالج خادم DNS نفسه طلباتك مع البروكسي وبدونه، فيستطيع مشغّله رؤية أسماء المواقع التي تفتحها.", "فعّل في تطبيق البروكسي خيار DNS البعيد (ويسمى 5h في SOCKS5) ليتولى الخادم البحث.")
        t("leak.dns.third_party_proxy", "Your DNS is run by a third party", "Lookups are answered by a server that is neither your network's nor on the proxy's address. That company can see the names of the sites you open. Many proxy apps do this by default.",
            "If you do not want this, choose another remote DNS server in the proxy app.",
            "خادم DNS تابع لجهة خارجية", "يجيب عن الطلبات خادم ليس تابعًا لشبكتك ولا يقع على عنوان البروكسي، وتستطيع هذه الجهة رؤية أسماء المواقع. كثير من تطبيقات البروكسي تفعل ذلك افتراضيًا.", "إن لم ترغب بذلك فاختر خادم DNS بعيدًا آخر في تطبيق البروكسي.")
        t("leak.webrtc.exposed_proxy", "Web pages can read your real address", "A page can use WebRTC, the browser feature for calls, to find your real address.",
            "Turn on UDP in your proxy app if the proxy type supports it. Otherwise turn off WebRTC in the browser if it allows that.",
            "تستطيع صفحات الويب قراءة عنوانك الحقيقي", "يمكن لأي صفحة استخدام WebRTC، وهي ميزة المكالمات في المتصفح، لمعرفة عنوانك الحقيقي.", "فعّل UDP في تطبيق البروكسي إن كان نوعه يدعم ذلك، وإلا فعطّل WebRTC في المتصفح إن أمكن.")
        t("leak.udp.same_proxy", "UDP traffic uses the proxy", "Calls, games and other UDP traffic do not show your real address.", "", "حركة UDP تستخدم البروكسي", "المكالمات والألعاب وغيرها من حركة UDP لا تُظهر عنوانك الحقيقي.", "")
        t("leak.udp.exposed_proxy", "UDP traffic goes around the proxy", "Calls, games and some web traffic leave through your normal network and show your real address.",
            "Turn on UDP in your proxy app, or block UDP if the proxy type cannot carry it.",
            "حركة UDP تمر خارج البروكسي", "تخرج المكالمات والألعاب وبعض حركة الويب عبر شبكتك العادية وتُظهر عنوانك الحقيقي.", "فعّل UDP في تطبيق البروكسي، أو احظره إن كان نوع البروكسي لا ينقله.")
        reason("no_baseline_proxy", "The app does not know your normal address, so it cannot tell whether it is hidden.",
            "Turn the proxy app off, open ProxyGuard, tap \"Record my normal address\", turn it back on and test again.",
            "لا يعرف التطبيق عنوانك المعتاد، فلا يستطيع معرفة ما إذا كان مخفيًا.", "أوقف تطبيق البروكسي وافتح ProxyGuard واضغط «سجّل عنواني المعتاد»، ثم شغّله وأعد الفحص.")
        reason("choose_type_proxy", "Android hides how another app's connection works, so the app needs you to pick the proxy type.",
            "Test again and pick the type under \"Your proxy type\". Your proxy app shows it next to the server name.",
            "يخفي أندرويد طريقة عمل الاتصال في تطبيق آخر، لذلك يحتاج التطبيق إلى أن تختار نوع البروكسي.", "أعد الفحص واختر النوع من «نوع البروكسي». ستجده في تطبيق البروكسي بجانب اسم الخادم.")

        reason("choose_type", "Android hides how another app's VPN works, so the app needs you to pick the connection type.",
            "Test again and pick the type under \"Your connection type\". Your VPN app shows it next to the server name.",
            "يخفي أندرويد طريقة عمل VPN في تطبيق آخر، لذلك يحتاج التطبيق إلى أن تختار نوع الاتصال.", "أعد الفحص واختر النوع من «نوع اتصالك». ستجده في تطبيق VPN بجانب اسم الخادم.")
        reason("needs_address", "This check talks to the server directly, so it needs the server's address and port.",
            "Test again and add the server address and port. Never add a password; the app does not need one.",
            "يتصل هذا الفحص بالخادم مباشرة، لذلك يحتاج إلى عنوان الخادم والمنفذ.", "أعد الفحص وأضف عنوان الخادم والمنفذ. لا تضف كلمة مرور، فالتطبيق لا يحتاجها.")
        reason("server_silent", "The server did not answer in the expected way at that address.", "Check the address, the port and the connection type, then test again.",
            "لم يُجب الخادم بالشكل المتوقع على هذا العنوان.", "تحقق من العنوان والمنفذ ونوع الاتصال ثم أعد الفحص.")
        reason("ask_cipher", "This type can be set up with strong or weak encryption, and only its config shows which.",
            "Ask your provider which cipher is used. AES-GCM and ChaCha20-Poly1305 are strong. BF-CBC, DES, RC4 and \"none\" are not.",
            "يمكن إعداد هذا النوع بتشفير قوي أو ضعيف، ولا يظهر ذلك إلا في ملف الإعداد.", "اسأل مزودك عن خوارزمية التشفير. AES-GCM و ChaCha20-Poly1305 قويتان، أما BF-CBC و DES و RC4 و none فلا.")
        reason("tunnel_answers", "Your VPN or proxy app answers every connection itself, so open and closed ports look the same from this phone.",
            "To check the server's ports, run the test from another network without the VPN.",
            "يجيب تطبيق VPN أو البروكسي بنفسه عن كل اتصال، فتبدو المنافذ المفتوحة والمغلقة متشابهة من هذا الهاتف.", "لفحص منافذ الخادم أجرِ الفحص من شبكة أخرى دون VPN.")

        t("encryption.link.strong_type", "This connection type encrypts your traffic", "The type you picked always encrypts traffic between the phone and the server. The app cannot see the tunnel itself, so this rests on your choice.", "",
            "هذا النوع من الاتصال يشفّر حركتك", "النوع الذي اخترته يشفّر الحركة دائمًا بين الهاتف والخادم. لا يستطيع التطبيق رؤية النفق نفسه، لذلك تعتمد النتيجة على اختيارك.", "")
        t("encryption.link.tls_told", "This connection type uses TLS", "TLS encrypts traffic between the phone and the server. Add the server address to test it for real.", "",
            "هذا النوع من الاتصال يستخدم TLS", "يشفّر TLS الحركة بين الهاتف والخادم. أضف عنوان الخادم لفحصه فعليًا.", "")
        t("encryption.link.tls_seen", "The server uses TLS", "The app reached your server and it answered with TLS, so traffic to it is encrypted.", "",
            "يستخدم الخادم TLS", "وصل التطبيق إلى خادمك وأجاب باستخدام TLS، أي أن الحركة إليه مشفرة.", "")
        t("encryption.link.tls_missing", "The server does not answer with TLS", "You picked a TLS type, but the server did not speak TLS on that port. Traffic may not be encrypted.",
            "Check the port. If it is right, turn on TLS on the server and in your VPN or proxy app.",
            "لا يجيب الخادم باستخدام TLS", "اخترت نوعًا يستخدم TLS لكن الخادم لم يستخدمه على هذا المنفذ. قد لا تكون الحركة مشفرة.", "تحقق من المنفذ. إن كان صحيحًا ففعّل TLS على الخادم وفي تطبيق VPN أو البروكسي.")
        t("encryption.link.weak_type", "This connection type is outdated", "VMess without TLS uses its own older encryption and is easy to recognise. L2TP encrypts only when IPsec is added.",
            "Move to WireGuard, VLESS with REALITY, or any type with TLS.",
            "هذا النوع من الاتصال قديم", "يستخدم VMess دون TLS تشفيرًا خاصًا أقدم ويسهل التعرف عليه. أما L2TP فلا يشفّر إلا مع IPsec.", "انتقل إلى WireGuard أو VLESS مع REALITY أو أي نوع يستخدم TLS.")
        t("encryption.link.plain_type", "This connection type does not encrypt", "The type you picked sends traffic to the server without encryption. Your network can see which sites you open, and everything on sites without HTTPS.",
            "Move to WireGuard, VLESS with REALITY, or any type with TLS.",
            "هذا النوع من الاتصال لا يشفّر", "النوع الذي اخترته يرسل الحركة إلى الخادم دون تشفير. تستطيع شبكتك رؤية المواقع التي تفتحها وكل محتوى المواقع التي لا تستخدم HTTPS.", "انتقل إلى WireGuard أو VLESS مع REALITY أو أي نوع يستخدم TLS.")
        t("encryption.link.pptp", "PPTP is broken", "PPTP encryption can be opened with known tools. Treat it as no protection.", "Stop using PPTP. Move to WireGuard, OpenVPN or IKEv2.",
            "بروتوكول PPTP مكسور", "يمكن فك تشفير PPTP بأدوات معروفة. اعتبره دون حماية.", "توقف عن استخدام PPTP وانتقل إلى WireGuard أو OpenVPN أو IKEv2.")
        t("encryption.strength.modern", "The encryption is modern", "This type has no weak settings to choose: it always uses current encryption with fresh keys.", "",
            "التشفير حديث", "لا توجد في هذا النوع إعدادات ضعيفة: يستخدم دائمًا تشفيرًا حديثًا بمفاتيح متجددة.", "")
        t("encryption.strength.tls_good", "The server's TLS is strong", "The certificate is genuine and the keys change for each connection, so recorded traffic cannot be opened later.", "",
            "إعداد TLS على الخادم قوي", "الشهادة أصلية والمفاتيح تتغير في كل اتصال، فلا يمكن فك حركة مسجّلة لاحقًا.", "")
        t("encryption.strength.no_forward_secrecy", "Recorded traffic could be opened later", "The server uses one long-term key. Whoever gets it can open traffic recorded earlier.", "Turn on TLS 1.3 on the server, or allow only ECDHE ciphers.",
            "قد تُفك حركة مسجّلة لاحقًا", "يستخدم الخادم مفتاحًا واحدًا طويل الأمد، ومن يحصل عليه يستطيع فك حركة سُجّلت سابقًا.", "فعّل TLS 1.3 على الخادم أو اسمح بخوارزميات ECDHE فقط.")
        t("encryption.strength.bad_certificate", "The server's certificate is not trusted", "Android does not trust the certificate, so someone could stand between you and the server. Apps that connect anyway have certificate checks turned off.",
            "Install a genuine certificate, for example from Let's Encrypt, and turn off \"allow insecure\" in the VPN or proxy app.",
            "شهادة الخادم غير موثوقة", "لا يثق أندرويد بهذه الشهادة، فقد يقف شخص بينك وبين الخادم. التطبيقات التي تتصل رغم ذلك عُطّل فيها التحقق من الشهادة.", "ثبّت شهادة أصلية، من Let's Encrypt مثلًا، وأوقف خيار allowInsecure في تطبيق VPN أو البروكسي.")
        t("auth.method.keys", "The login uses keys", "This type proves who you are with keys, which are not sent over the network.", "", "يستخدم تسجيل الدخول مفاتيح", "يثبت هذا النوع هويتك بمفاتيح لا تُرسل عبر الشبكة.", "")
        t("auth.method.inside", "The login is protected", "Your ID or password travels inside encryption, so others on the network cannot read it.", "", "تسجيل الدخول محمي", "ينتقل المعرّف أو كلمة المرور داخل التشفير، فلا يستطيع الآخرون على الشبكة قراءته.", "")
        t("auth.method.shared_key", "The login may use a shared key", "Many L2TP services give all customers the same key. Anyone who has it can pretend to be the server.", "Ask for a certificate or your own key, or move to IKEv2 or WireGuard.",
            "قد يستخدم تسجيل الدخول مفتاحًا مشتركًا", "تعطي خدمات L2TP كثيرة المفتاح نفسه لجميع العملاء، ومن يملكه يستطيع انتحال الخادم.", "اطلب شهادة أو مفتاحًا خاصًا بك، أو انتقل إلى IKEv2 أو WireGuard.")
        t("auth.method.readable", "The login can be read on the network", "This type sends the ID or password without encryption. Anyone on the way can copy it and use your service.", "Move to a type with encryption. Until then, avoid shared Wi-Fi.",
            "يمكن قراءة تسجيل الدخول على الشبكة", "يرسل هذا النوع المعرّف أو كلمة المرور دون تشفير، فيستطيع أي شخص في الطريق نسخه واستخدام خدمتك.", "انتقل إلى نوع مشفّر. وحتى ذلك الحين تجنب شبكات Wi-Fi المشتركة.")
        t("auth.method.broken", "The PPTP login can be cracked", "A recorded PPTP login reveals the password with known tools.", "Stop using PPTP, and change that password anywhere else you use it.",
            "يمكن كسر تسجيل دخول PPTP", "يكشف تسجيل دخول PPTP المسجَّل كلمة المرور بأدوات معروفة.", "توقف عن استخدام PPTP وغيّر كلمة المرور هذه أينما استخدمتها.")
        t("auth.anonymous.open_inside", "The server lets you in without a login from inside", "It accepted a connection without a login, but the test came through the tunnel itself. The server may treat outsiders differently.", "Test again from another network. If it still answers, require a login.",
            "يقبلك الخادم دون تسجيل دخول من الداخل", "قبل اتصالًا دون تسجيل دخول، لكن الفحص جاء عبر النفق نفسه. قد يعامل الخادم الغرباء بشكل مختلف.", "أعد الفحص من شبكة أخرى. إن أجاب أيضًا فاطلب تسجيل الدخول.")
        t("exposure.local_proxy.none", "No open proxy port on this phone", "The default ports of common VPN or proxy apps are closed to other apps.", "", "لا يوجد منفذ بروكسي مفتوح على الهاتف", "المنافذ الافتراضية لتطبيقات VPN والبروكسي الشائعة مغلقة أمام التطبيقات الأخرى.", "")
        t("exposure.local_proxy.protected", "The proxy port on this phone asks for a login", "Other apps can see the port but cannot use it without the password.", "", "منفذ البروكسي على الهاتف يطلب تسجيل دخول", "تستطيع التطبيقات الأخرى رؤية المنفذ لكنها لا تستطيع استخدامه دون كلمة المرور.", "")
        t("exposure.local_proxy.open", "Any app on this phone can use your proxy", "Your VPN or proxy app opened a proxy port without a password. Any other app can use it, even one you left out of the tunnel, and can learn your server's address.",
            "In your VPN or proxy app's settings, set a username and password for the local SOCKS or mixed port, or turn it off. In v2rayNG and similar apps, look under Settings for the local proxy port.",
            "يستطيع أي تطبيق على الهاتف استخدام البروكسي", "فتح تطبيق VPN أو البروكسي منفذ بروكسي دون كلمة مرور. يستطيع أي تطبيق آخر استخدامه، حتى الذي استثنيته من النفق، ومعرفة عنوان خادمك.",
            "من إعدادات تطبيق VPN أو البروكسي ضع اسم مستخدم وكلمة مرور لمنفذ SOCKS أو المنفذ المختلط المحلي، أو أوقفه. في v2rayNG والتطبيقات المشابهة ابحث في الإعدادات عن منفذ البروكسي المحلي.")
        t("exposure.local_network.closed", "Others on your Wi-Fi cannot use your proxy", "No open proxy port was found on this phone's network address.", "", "لا يستطيع الآخرون على شبكتك استخدام البروكسي", "لم يُعثر على منفذ بروكسي مفتوح على عنوان الهاتف في الشبكة.", "")
        t("exposure.local_network.open", "Others on your Wi-Fi can use your proxy", "The proxy port also answers on the network. Anyone on the same Wi-Fi can use your service through this phone.", "In your VPN or proxy app, turn off \"Allow connections from LAN\", or set a password for the port.",
            "يستطيع الآخرون على شبكتك استخدام البروكسي", "يجيب منفذ البروكسي على الشبكة أيضًا، فيستطيع أي شخص على شبكة Wi-Fi نفسها استخدام خدمتك عبر هذا الهاتف.", "أوقف في تطبيق VPN أو البروكسي خيار «السماح بالاتصالات من الشبكة المحلية» أو ضع كلمة مرور للمنفذ.")
        t("exposure.server_ports.closed", "No risky ports are open on the server", "None of the ten ports tested answered. Other ports were not tested.", "", "لا توجد منافذ خطرة مفتوحة على الخادم", "لم يُجب أي من المنافذ العشرة المختبَرة. لم تُختبر منافذ أخرى.", "")
        t("exposure.server_ports.some", "The server shows extra services", "Ports often used by proxies or file transfer are open. Websites that check for them can tell the address is a proxy.", "Close the ports you do not need in the server's firewall.",
            "يُظهر الخادم خدمات إضافية", "توجد منافذ مفتوحة تستخدمها عادة البروكسيات أو نقل الملفات. تستطيع المواقع التي تفحصها معرفة أن العنوان بروكسي.", "أغلق المنافذ التي لا تحتاجها في جدار حماية الخادم.")
        t("exposure.server_ports.risky", "The server shows risky services", "A database, remote control or admin panel port answers. Attackers look for these first.", "Close these ports in the server's firewall, or allow only your own address. Reach them through SSH or the VPN instead.",
            "يُظهر الخادم خدمات خطرة", "يجيب منفذ قاعدة بيانات أو تحكم عن بعد أو لوحة إدارة، وهي أول ما يبحث عنه المهاجمون.", "أغلق هذه المنافذ في جدار حماية الخادم أو اسمح لعنوانك فقط، واستخدمها عبر SSH أو VPN.")

        t("seen.network.hosting", "Your address belongs to a hosting company", "Home and mobile users do not have such addresses, so websites can tell this is a VPN or proxy.", "Only an address from a home or mobile provider looks ordinary. It does not make the connection safer.",
            "عنوانك تابع لشركة استضافة", "لا يملك مستخدمو المنازل والهواتف عناوين كهذه، فتعرف المواقع أن هذا VPN أو بروكسي.", "لا يبدو عاديًا إلا عنوان من مزود منزلي أو شركة هاتف، لكنه لا يجعل الاتصال أكثر أمانًا.")
        t("seen.network.ordinary", "Your address is not on our list of hosting companies", "It looks like an ordinary provider. Paid databases know more networks and may disagree.", "", "عنوانك ليس ضمن شركات الاستضافة المعروفة لدينا", "يبدو كمزود عادي. تعرف قواعد البيانات المدفوعة شبكات أكثر وقد تختلف نتيجتها.", "")
        t("seen.hostname.server", "The host name looks like a server", "The name behind your address contains words that servers use.", "Change the reverse DNS name in your server provider's control panel.",
            "اسم المضيف يبدو كخادم", "يحتوي الاسم المرتبط بعنوانك على كلمات تستخدمها الخوادم.", "غيّر اسم DNS العكسي من لوحة تحكم مزود الخادم.")
        t("seen.hostname.ordinary", "The host name looks ordinary", "The name behind your address does not point to a server or VPN.", "", "اسم المضيف يبدو عاديًا", "لا يشير الاسم المرتبط بعنوانك إلى خادم أو VPN.", "")
        t("seen.hostname.none", "The address has no host name", "This is common and says little.", "", "لا يوجد اسم مضيف للعنوان", "هذا شائع ولا يدل على الكثير.", "")
        t("seen.blacklist.listed", "Your address is on a blacklist", "Someone used this address for spam or attacks. Some sites may block you or show more captchas.", "Change to another server, or ask the list to remove the address if it is yours.",
            "عنوانك على قائمة سوداء", "استخدم أحدهم هذا العنوان لإرسال رسائل مزعجة أو لهجمات. قد تحظرك بعض المواقع أو تُظهر اختبارات أكثر.", "انتقل إلى خادم آخر، أو اطلب من القائمة إزالة العنوان إن كان لك.")
        t("seen.blacklist.clean", "Your address is not on the blacklists that answered", "Only lists that proved they were working were counted.", "", "عنوانك ليس على القوائم السوداء التي أجابت", "احتُسبت فقط القوائم التي ثبت أنها تعمل.", "")
        t("seen.timezone.match", "The time zone matches", "Your phone's clock fits the place of your address.", "", "المنطقة الزمنية متطابقة", "ساعة هاتفك تناسب مكان العنوان.", "")
        t("seen.timezone.differs", "The time zone does not match", "A website can read your phone's time zone and see that it does not fit the address.", "Pick a server in your own time zone, or set the phone's time zone by hand while you use the VPN.",
            "المنطقة الزمنية غير متطابقة", "تستطيع المواقع قراءة منطقة هاتفك الزمنية وملاحظة أنها لا تناسب العنوان.", "اختر خادمًا في منطقتك الزمنية، أو اضبط المنطقة يدويًا أثناء استخدام VPN.")
        t("seen.language.match", "The language does not stand out", "Your phone's language is common for the country of your address.", "", "اللغة لا تلفت الانتباه", "لغة هاتفك شائعة في بلد العنوان.", "")
        t("seen.language.differs", "The language stands out", "Your phone's language is unusual for the country of your address. Many travellers and migrants have the same mismatch, so this is a weak sign.", "",
            "اللغة تلفت الانتباه", "لغة هاتفك غير معتادة في بلد العنوان. هذا حال كثير من المسافرين والمهاجرين، فهي علامة ضعيفة.", "")
        t("seen.dns_country.match", "DNS is in the same country", "The DNS server and your address are in the same country.", "", "خادم DNS في البلد نفسه", "خادم DNS وعنوانك في البلد نفسه.", "")
        t("seen.dns_country.differs", "DNS is in another country", "Websites can see that your DNS server and your address are in different countries.", "Use the DNS server of your VPN, in the same country as the VPN server.",
            "خادم DNS في بلد آخر", "تستطيع المواقع ملاحظة أن خادم DNS وعنوانك في بلدين مختلفين.", "استخدم خادم DNS الخاص بالـ VPN وفي بلد الخادم نفسه.")
        t("seen.latency.gap", "The delay looks like a proxy", "Connections open much faster than answers arrive. A website sees the reverse side of this gap and can tell that something stands between you and it. Some mobile networks cause it too.", "This comes with proxy types such as VLESS, Shadowsocks and SOCKS. WireGuard does not have it. A server closer to you makes the gap smaller.",
            "التأخير يشبه البروكسي", "تُفتح الاتصالات أسرع بكثير من وصول الردود. يرى الموقع الجانب الآخر من هذا الفرق فيعرف أن هناك وسيطًا بينك وبينه. بعض شبكات الهاتف تسبب ذلك أيضًا.", "يرافق هذا أنواع البروكسي مثل VLESS و Shadowsocks و SOCKS، ولا يحدث في WireGuard. كلما كان الخادم أقرب إليك صغر الفرق.")
        t("seen.latency.even", "The delay does not give a proxy away", "Opening a connection takes as long as an answer. This is measured from the phone; a website can measure more exactly.", "", "التأخير لا يكشف بروكسي", "يستغرق فتح الاتصال وقت وصول الرد نفسه. قيس هذا من الهاتف، وتستطيع المواقع قياسه بدقة أكبر.", "")
        t("seen.http3.works", "HTTP/3 works", "Your connection carries the newest web protocol, as ordinary connections do.", "", "بروتوكول HTTP/3 يعمل", "ينقل اتصالك أحدث بروتوكولات الويب كالاتصالات العادية.", "")
        t("seen.http3.not_carried", "HTTP/3 does not work", "Most ordinary connections carry HTTP/3. Its absence is a weak sign of a proxy.", "Turn on UDP in your VPN or proxy app and on the server.", "بروتوكول HTTP/3 لا يعمل", "تنقل معظم الاتصالات العادية HTTP/3، وغيابه علامة ضعيفة على البروكسي.", "فعّل UDP في تطبيق VPN أو البروكسي وعلى الخادم.")
        t("seen.packet_size.tunnel", "Packets are smaller than usual", "Tunnels leave less room in each packet. With WireGuard and OpenVPN, websites can notice this.", "Raising the size can break the connection, so leave it unless your provider says otherwise.",
            "الحزم أصغر من المعتاد", "تترك الأنفاق مساحة أقل في كل حزمة. مع WireGuard و OpenVPN تستطيع المواقع ملاحظة ذلك.", "قد يؤدي تكبير الحجم إلى تعطل الاتصال، فاتركه ما لم يطلب مزودك غير ذلك.")
        t("seen.packet_size.ordinary", "Packet size looks ordinary", "The tunnel does not shrink packets on this phone.", "", "حجم الحزم يبدو عاديًا", "لا يصغّر النفق الحزم على هذا الهاتف.", "")
        reason("no_webview", "The web page test could not run on this phone.", "Update Android System WebView, then test again.",
            "تعذر تشغيل اختبار صفحة الويب على هذا الهاتف.", "حدّث Android System WebView ثم أعد الفحص.")
        reason("needs_permission", "This probe runs only when you confirm that you own the proxy or may test it.", "Tick the permission box before the test if it applies to you.",
            "لا يعمل هذا الفحص إلا إذا أكدت أنك تملك البروكسي أو يحق لك فحصه.", "ضع علامة على مربع الإذن قبل الفحص إن كان ينطبق عليك.")
    }

    fun has(checkId: String, code: String) = "$checkId.$code" in table || "*.$code" in table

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
        Category.EXPOSURE -> if (l == Lang.AR) "الانكشاف" else "Exposure"
        Category.VISIBILITY -> if (l == Lang.AR) "ما تراه المواقع" else "What websites see"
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
        Cap.PPTP -> "PPTP"
        Cap.OPEN_PROXY -> if (l == Lang.AR) "بروكسي مفتوح" else "Open proxy"
    }
    fun test(kind: ConnectionKind, mode: TestMode, l: Lang) = when {
        kind == ConnectionKind.WIFI_PROXY -> if (l == Lang.AR) "بروكسي Wi-Fi" else "Wi-Fi proxy"
        mode == TestMode.PROXY -> if (l == Lang.AR) "بروكسي" else "Proxy"
        else -> "VPN"
    }

    /** What a proxy does not do by design. Stated once and never scored. */
    fun proxyNote(kind: ConnectionKind, l: Lang) = if (kind == ConnectionKind.WIFI_PROXY) {
        if (l == Lang.AR) "بروكسي Wi-Fi ينقل حركة الويب فقط. المكالمات والألعاب وأي تطبيق يتجاهل البروكسي تتصل مباشرة وتُظهر عنوانك الحقيقي. هذه طبيعة البروكسي ولا تؤثر في النتيجة."
        else "A Wi-Fi proxy carries web traffic only. Calls, games and any app that ignores the proxy connect directly and show your real address. That is how a proxy works, so it does not affect the score."
    } else {
        if (l == Lang.AR) "ينقل البروكسي ما يُرسل إليه فقط. التطبيقات والمواقع المستثناة في تطبيق البروكسي تتصل مباشرة وتُظهر عنوانك الحقيقي. هذه طبيعة البروكسي ولا تؤثر في النتيجة."
        else "A proxy carries only what is sent to it. Apps and sites you leave out in the proxy app connect directly and show your real address. That is how a proxy works, so it does not affect the score."
    }

    fun serverType(t: ServerType, l: Lang) = when (t) {
        ServerType.WIREGUARD -> "WireGuard"
        ServerType.OPENVPN -> "OpenVPN"
        ServerType.IKEV2 -> "IKEv2 / IPsec"
        ServerType.REALITY -> "VLESS + REALITY"
        ServerType.TLS -> if (l == Lang.AR) "VLESS أو VMess أو Trojan مع TLS" else "VLESS, VMess or Trojan with TLS"
        ServerType.HTTPS -> if (l == Lang.AR) "بروكسي HTTPS" else "HTTPS proxy"
        ServerType.QUIC -> "Hysteria2 / TUIC"
        ServerType.SHADOWSOCKS -> "Shadowsocks"
        ServerType.VMESS -> if (l == Lang.AR) "VMess دون TLS" else "VMess without TLS"
        ServerType.VLESS_PLAIN -> if (l == Lang.AR) "VLESS دون TLS" else "VLESS without TLS"
        ServerType.SOCKS5 -> "SOCKS5"
        ServerType.HTTP -> if (l == Lang.AR) "بروكسي HTTP" else "HTTP proxy"
        ServerType.L2TP -> "L2TP"
        ServerType.PPTP -> "PPTP"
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
