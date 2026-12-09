#!/usr/bin/env python3
"""2.02: صفحة «حكم يومية» تخرج من التطبيق بكل أزرارها ومداخلها.

قرار فتحي، تليجرام 84753864، 9 ديسمبر 2026: «صفحه حكم يوميا انا عايزك تحذفها خالص».
الصفحة كانت تبويبًا داخل assets/tools/index.html (view + قالب تطبيق كامل في iframe)،
والصفحة 4.4 ميجا ما بتسافرش في جيت من محرر الويب، فالحذف بيسافر كسكريبت زي باقي
تعديلات الصفحة: build.sh بينده عليه بعد آخر باتش في السلسلة، وقبل الحراس، فكل الحراسات
بتشوف الناتج بعد الحذف.

اللي بيتشال:
  - الصفحة نفسها: #planetaryView، وقالبها id=planetaryAppTemplate (اللي كان بيتحمّل في
    #planetaryFrame)، ومربع «نصائح السلوك إلى الله» اللي كان جواها، وسكريبت نصائح السلوك.
  - مداخلها: صف القائمة الجانبية، وثلاث أزرار «حكم يومية» في صفحات تانية، ومدخلين في
    البحث (CMD_ITEMS وTAB_MAP).
  - ربطها: ensurePlanetaryFrame وplanetaryFrameLoaded، وفرع switchTab، والتبويب الافتراضي
    (كان 'planetary'، بقى 'dhikr')، وقايمة إخفاء الصفحات، وقايمة viewRoot، وقايمة
    awRefreshSortBars، وغلاف الحماية في ensureFramesOnDemand، وتنويه «مواقيت تقديرية».
  - أدوات المشرف اللي كانت بتشتغل عليها بس: aw-boxdel (حذف مربعات الصفحة الأولى) و
    aw-v56 (تطويل إطارها)، وقواعد CSS بتخصها.

اللي بيفضل زي ما هو: planetaryHour() — بتستخدمها صفحة «رصد اللحظة» (miqatView) في
حساب الساعة الكوكبية، وهي مش جزء من الصفحة المشالة.

بيشتغل مرة واحدة: لو الصفحة مش موجودة أصلًا بيقول كده وبيخرج 0 من غير ما يلمس الملف.
"""
import re
import sys

REL = 'app/src/main/assets/tools/index.html'

# نصوص ممنوعة بعد الحذف: لو أي واحد منها فضل، الحذف ناقص والبناء بيقف.
FORBIDDEN = (
    'planetaryView',
    'planetaryFrame',
    'planetaryAppTemplate',
    'ensurePlanetaryFrame',
    'planetaryFrameLoaded',
    'planetaryTipsBox',
    'awExtra_planetary',
    'aw_boxdel_planetary',
    "switchTab('planetary')",
    "switchTab(\\'planetary\\')",
    "sidebarGo('planetary')",
    'awSulukTip',
    'aw_suluk_tip',
    'حكم يومية',
    '__PLANETARY_END__',
)

# اللي لازم يفضل: الحساب اللي صفحة رصد اللحظة بتستخدمه
KEEP = ('function planetaryHour(',)


class Stop(Exception):
    pass


def once(s, old, new, what):
    n = s.count(old)
    if n != 1:
        raise Stop('%s: موجود %d مرة، متوقع 1' % (what, n))
    return s.replace(old, new, 1)


def drop_line(s, marker, what):
    """يشيل السطر الكامل اللي فيه العلامة، وبيتأكد إن العلامة في سطر واحد بس."""
    lines = s.split('\n')
    hits = [i for i, ln in enumerate(lines) if marker in ln]
    if len(hits) != 1:
        raise Stop('%s: العلامة في %d سطر، متوقع 1' % (what, len(hits)))
    del lines[hits[0]]
    return '\n'.join(lines)


def cut(s, start, end, what, back_to_line_start=False):
    """يشيل من بداية start لحد آخر end (شامل)، ويتأكد إن start مرة واحدة."""
    n = s.count(start)
    if n != 1:
        raise Stop('%s: البداية موجودة %d مرة، متوقع 1' % (what, n))
    i = s.index(start)
    if back_to_line_start:
        i = s.rindex('\n', 0, i) + 1
    j = s.find(end, i)
    if j < 0:
        raise Stop('%s: مش لاقي النهاية %r' % (what, end[:40]))
    return s[:i] + s[j + len(end):]


def main():
    data = open(REL, 'rb').read()
    s = data.decode('utf-8')
    if '<div id="planetaryView"' not in s:
        print('index.html: صفحة «حكم يومية» مش موجودة أصلًا — مفيش حاجة تتشال')
        return 0

    # 1) الصفحة نفسها: من تعليق الصفحة لآخر إطارها
    s = cut(s, '<!-- ===== صفحة حكم يومية ===== -->',
            '<iframe id="planetaryFrame" title="حكم يومية"></iframe>\n        </div>\n',
            'view الصفحة')

    # 2) قالب التطبيق اللي كان بيتحمّل في الإطار (مع تعليقاته)
    s = cut(s, '<!-- ======= قالب تطبيق حكم يومية',
            '__PLANETARY_END__\n</script>\n',
            'قالب الصفحة', back_to_line_start=True)

    # 3) صف القائمة الجانبية
    s = drop_line(s, "sidebarGo('planetary')", 'صف القائمة الجانبية')

    # 4) ثلاث أزرار بتفتح الصفحة من صفحات تانية
    s = once(s,
             "'<button onclick=\"switchTab(\\'planetary\\')\" class=\"mt-2 text-xs px-3 py-1.5 rounded-lg bg-sky-700 text-white\">حكم يومية الحية</button></div>'+",
             "'</div>'+",
             'زر «حكم يومية الحية»')
    s = drop_line(s, 'bg-sky-800 text-white" onclick="switchTab(\\\'planetary\\\')">حكم يومية',
                  'زر «حكم يومية» في الرفيق')
    s = once(s,
             '<button class="awp-btn" onclick="switchTab(\\\'planetary\\\')">حكم يومية</button>',
             '',
             'زر «حكم يومية» في التقويم')

    # 5) مدخلين في البحث
    s = drop_line(s, "{t:'حكم يومية', k:'planetary planet كواكب'", 'مدخل البحث CMD_ITEMS')
    s = drop_line(s, "{t:'حكم يومية', tab:'planetary', k:'كواكب ساعات'}", 'مدخل البحث TAB_MAP')

    # 6) الربط في switchTab والتحميل
    s = cut(s, '        function ensurePlanetaryFrame() {',
            'frame.srcdoc = html;\n        }\n\n',
            'ensurePlanetaryFrame')
    s = drop_line(s, "document.getElementById('planetaryView').classList.add('hidden');",
                  'إخفاء الصفحة في switchTab')
    s = once(s,
             "            } else if (tab === 'planetary') {\n"
             "                document.getElementById('appTitle').innerText = 'حكم يومية';\n"
             "                document.getElementById('dhikrHeaderActions').classList.add('hidden');\n"
             "                document.getElementById('planetaryView').classList.remove('hidden');\n"
             "                ensurePlanetaryFrame();\n",
             '',
             'فرع planetary في switchTab')
    s = drop_line(s, 'let planetaryFrameLoaded = false;', 'planetaryFrameLoaded')

    # 7) التبويب الافتراضي: الصفحة كانت هي اللي التطبيق بيفتح عليها
    s = once(s, "let activeTab = 'planetary'; // Default page is now Planetary",
             "let activeTab = 'dhikr'; // الافتراضي بعد شيل الصفحة", 'activeTab')
    s = once(s, "if (activeTab === 'wird' || activeTab === 'planetary') switchTab('dhikr');",
             "if (activeTab === 'wird') switchTab('dhikr');", 'handleRoute')
    s = once(s,
             "switchTab('planetary'); // الحفاظ على الصفحة الافتراضية الأصلية ما لم يحدد المستخدم قسمًا",
             "switchTab('dhikr'); // الافتراضي بعد شيل الصفحة", 'onload')

    # 8) قوايم فيها اسم الصفحة
    s = once(s, "'wirdView','homeView','planetaryView','sectionView'",
             "'wirdView','homeView','sectionView'", 'awRefreshSortBars')
    s = once(s, "'wirdView','planetaryView',", "'wirdView',", 'viewRoot')

    # 9) غلاف الحماية
    s = cut(s, "    if(typeof window.ensurePlanetaryFrame==='function'){",
            'window.ensurePlanetaryFrame._safe = true;\n      }\n    }\n',
            'ensureFramesOnDemand')

    # 10) تنويه «المواقيت تقديرية» اللي كان بيتحط فوق الإطار
    s = cut(s, '    /* تنويه حكم يومية */', '    }catch(e){}\n', 'تنويه الصفحة')

    # 11) مربع «نصائح السلوك إلى الله» كان جوه الصفحة: سكريبتها وقواعد الثيم بتاعها
    s = cut(s, '<script>\n/* ══ نصائح السلوك إلى الله', '</script>\n', 'سكريبت نصائح السلوك')
    for marker in ('body.aw-theme-light #awSulukTipMeta{',
                   'body.aw-theme-light #awSulukTipText{',
                   'body.aw-theme-light #awSulukTipPrev,body.aw-theme-light #awSulukTipRand{',
                   'body.aw-theme-light #awSulukTipNext{',
                   'body.aw-theme-light #planetaryTipsBox{',
                   'body.aw-theme-light #planetaryTipsBox h3{',
                   'body.aw-theme-light #planetaryTipsBox .text-lg{'):
        s = drop_line(s, marker, 'ثيم فاتح: ' + marker)

    # 12) أدوات المشرف اللي كانت بتشتغل على الصفحة بس
    s = cut(s, '<style id="aw-boxdel-css">', '</script>\n', 'أداة حذف المربعات')
    s = cut(s, '<script id="aw-v56-js">', '</script>\n', 'تطويل إطار الصفحة')
    s = drop_line(s, '#planetaryFrame{min-height:0!important}', 'CSS الإطار')

    # 13) قواعد CSS بتخص الصفحة
    s = drop_line(s, 'body:has(#planetaryView:not(.hidden)) #awDayNightBar', 'شريط النهار للصفحة')
    s = drop_line(s, '#awExtra_planetary > p:only-child', 'CSS مربعات الصفحة')
    s = once(s, '#wirdFrame, #planetaryFrame {', '#wirdFrame {', 'CSS الإطارات')
    s = once(s, '#wirdView.hidden, #planetaryView.hidden,', '#wirdView.hidden,', 'CSS الإخفاء')

    # 14) جُمل في شروح الأدوات كانت بتوجّه لصفحة اتشالت
    s = once(s, 'تُحسب من غروب بلدك — راجع صفحة حكم يومية والرزنامة الفلكية.',
             'تُحسب من غروب بلدك — راجع الرزنامة الفلكية.', 'شرح الأسبوع الخاص')
    s = once(s, 'احفظ أو افتح حكم يومية.', 'احفظ.', 'شرح حوار ووصفة')
    s = once(s, 'افتح حكم يومية الحية للشروق والغروب.', 'الشروق والغروب من صفحة مواقيت الصلاة.',
             'شرح التوقيت')

    # 15) عنوان الهيدر الثابت: كان اسم الصفحة
    s = once(s, 'id="appTitle" class="text-lg sm:text-xl font-bold bg-gradient-to-r from-emerald-400 to-teal-200 bg-clip-text text-transparent truncate">\n                        حكم يومية\n',
             'id="appTitle" class="text-lg sm:text-xl font-bold bg-gradient-to-r from-emerald-400 to-teal-200 bg-clip-text text-transparent truncate">\n                        أوراد وروحانيات\n',
             'عنوان الهيدر')

    # 15) تغيير الثيم كان بيعيد تحميل إطار الصفحة
    s = once(s,
             "try{if(typeof planetaryFrameLoaded!=='undefined'&&planetaryFrameLoaded){planetaryFrameLoaded=false;ensurePlanetaryFrame();}}catch(e){}",
             '', 'إعادة تحميل الإطار عند تغيير الثيم')

    # 16) مفتاح تخزين نصائح السلوك (كانت جوه الصفحة) من قايمة المفاتيح
    s = once(s, "'aw_light_mode_v1','aw_last_tab_v1','aw_suluk_tip_idx_v1',",
             "'aw_light_mode_v1','aw_last_tab_v1',", 'مفتاح نصائح السلوك')

    # 17) نص في الإعدادات كان بيسمّي الصفحتين اللي الثيم مش بيغطيهم
    s = once(s, 'ولا يشمل صفحتي وردي اليومي وحكم يومية.',
             'ولا يشمل صفحة وردي اليومي.', 'نص الثيم في الإعدادات')

    # التحقق: مفيش أثر للصفحة، والحساب اللي صفحة رصد اللحظة بتستخدمه موجود
    left = [m for m in FORBIDDEN if m in s]
    if left:
        raise Stop('فضل أثر للصفحة بعد الحذف: %s' % ', '.join(left))
    missing = [k for k in KEEP if k not in s]
    if missing:
        raise Stop('اتشال حاجة مش من الصفحة: %s' % ', '.join(missing))

    out = s.encode('utf-8')
    open(REL, 'wb').write(out)
    print('index.html: صفحة «حكم يومية» اتشالت — %d بايت قبل، %d بعده' % (len(data), len(out)))
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except Stop as e:
        print('index.html: BUILD STOPPED - %s' % e)
        sys.exit(1)
