import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest

SCRIPTS=Path(__file__).resolve().parents[1]/'scripts'
sys.path.insert(0,str(SCRIPTS))
spec=importlib.util.spec_from_file_location('ui_style_guard',SCRIPTS/'check-ui-styles.py')
guard=importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)

class UiStyleGuardTest(unittest.TestCase):
    def test_new_screen_literals_are_rejected(self):
        for source in [
            'view.setTextColor(Color.WHITE)',
            'val color = getColor(R.color.accent_300)',
            'view.setPadding(0, 16, 0, 16)',
            'view.layoutParams = LinearLayout.LayoutParams(40, 20)',
            'view.alpha = 0.55f',
            'view.layoutParams.width = resources.displayMetrics.widthPixels / 3',
            'view.layoutParams.width = 48',
            'view.setTextSize(14f)',
            'view.setShadowLayer(3f, 0f, 0f, color)',
            'view.setTextColor(0xff003344.toInt())',
            'val width = dp(14)',
            'view.gravity = Gravity.CENTER',
            'val color = Color.argb(150, 0, 0, 0)',
            'paint.color = 0x99000000.toInt()',
            'val color = Color.parseColor("#ff0033")',
        ]:
            with self.subTest(source=source):
                self.assertTrue(guard.kotlin_findings(source),source)

    def test_theme_reads_and_dynamic_geometry_are_allowed(self):
        source='''
view.setTextColor(UiAppearance.color(context, R.attr.appTextColor))
view.alpha = UiAppearance.opacity(context, R.attr.appDisabledOpacity)
view.layoutParams.width = other.width
view.setPadding(left, top + insets.top, right, bottom)
'''
        self.assertEqual([],guard.kotlin_findings(source))

    def test_comments_and_labels_are_not_appearance_settings(self):
        source='''// view.alpha = 0.55f
val label = "Color.WHITE and dp(16)"
/* view.setPadding(1, 2, 3, 4) */
'''
        self.assertEqual([],guard.kotlin_findings(source))

    def test_layout_defaults_must_come_from_styles(self):
        source='''<TextView xmlns:android="http://schemas.android.com/apk/res/android"
android:id="@+id/new_title" android:textSize="14sp"
android:padding="16dp" android:textColor="?attr/appTextColor"/>'''
        self.assertEqual(3,len(guard.layout_findings(source)))

    def test_structural_layout_attributes_are_allowed(self):
        source='''<TextView xmlns:android="http://schemas.android.com/apk/res/android"
style="@style/Widget.App.Row.Title" android:id="@+id/title"
android:layout_width="match_parent" android:layout_height="wrap_content"
android:text="Example" android:visibility="gone"/>'''
        self.assertEqual([],guard.layout_findings(source))

    def test_frozen_code_cannot_be_used_to_hide_a_change(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            path=root/'app/src/main/java/Example.kt'
            path.parent.mkdir(parents=True)
            path.write_text('''import android.view.View
fun appearance() {
    if (amoled) { view.setTextColor(Color.WHITE) }
}
''')
            expected=guard.frozen_state(root)
            record=root/'.github/appearance/frozen-scope.json'
            record.parent.mkdir(parents=True)
            record.write_text(json.dumps(expected))
            self.assertEqual([],guard.frozen_findings(root))
            path.write_text(path.read_text().replace('Color.WHITE','Color.BLACK'))
            self.assertTrue(guard.frozen_findings(root))

    def test_density_multiplied_in_either_order_is_rejected(self):
        for source in [
            'popup.elevation = anchor.resources.displayMetrics.density * 8f',
            'val pad = (density * 6f).toInt()',
            'topMargin = (4 * dp).toInt()',
            'val h = (18 * density).toInt()',
            'return 16f * resources.displayMetrics.densityDpi.toFloat() / 160',
        ]:
            with self.subTest(source=source):
                self.assertTrue(guard.kotlin_findings('import android.view.View\n'+source))
        self.assertEqual([], guard.kotlin_findings(
            'val w = (UiAppearance.logicalDimension(resources, width) * density).toInt()'))

    def test_voice_settings_screens_are_scanned_but_speech_engine_code_is_frozen(self):
        self.assertFalse(guard.frozen(Path('app/src/main/res/layout/activity_voice_settings.xml')))
        self.assertFalse(guard.frozen(Path('app/src/main/java/x/ui/activities/VoiceBrowserActivity.kt')))
        self.assertTrue(guard.frozen(Path('app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt')))
        self.assertTrue(guard.frozen(Path('app/src/main/java/org/teslasoft/assistant/ui/chat/ChatComposerLayout.kt')))

    def test_the_message_box_part_of_the_chat_layout_is_frozen_and_the_rest_scanned(self):
        source='''<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android">
<LinearLayout android:id="@+id/keyboard_input" android:padding="8dp"><View android:elevation="2dp"/></LinearLayout>
<TextView android:id="@+id/title" android:textSize="14sp"/>
</FrameLayout>'''
        findings=guard.layout_findings(source, Path('app/src/main/res/layout/activity_chat.xml'))
        self.assertEqual(['@+id/title: textSize=14sp'], findings)
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            path=root/'app/src/main/res/layout/activity_chat.xml'
            path.parent.mkdir(parents=True)
            path.write_text(source)
            record=root/'.github/appearance/frozen-scope.json'
            record.parent.mkdir(parents=True)
            record.write_text(json.dumps(guard.frozen_state(root)))
            self.assertEqual([],guard.frozen_findings(root))
            path.write_text(source.replace('8dp','9dp'))
            self.assertTrue(guard.frozen_findings(root))

    def test_message_box_button_functions_are_frozen_and_skipped(self):
        source='''import android.view.View
class ChatActivity {
    internal fun micRecording() { button.setColorFilter(getColor(R.color.green)) }
    fun other() { view.alpha = 0.5f }
}
'''
        path=Path('app/src/main/java/x/ChatActivity.kt')
        reasons=[reason for _,_,reason in guard.kotlin_findings(source, path)]
        self.assertEqual(['literal appearance property'], reasons)
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            file=root/'app/src/main/java/x/ChatActivity.kt'
            file.parent.mkdir(parents=True)
            file.write_text(source)
            record=root/'.github/appearance/frozen-scope.json'
            record.parent.mkdir(parents=True)
            record.write_text(json.dumps(guard.frozen_state(root)))
            file.write_text(source.replace('R.color.green','R.color.red'))
            self.assertTrue(guard.frozen_findings(root))

    def test_new_ui_file_is_scanned_without_registering_it(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            path=root/'app/src/main/java/NewScreen.kt'
            path.parent.mkdir(parents=True)
            path.write_text('import android.widget.TextView\nfun paint() { view.alpha = 0.5f }\n')
            record=root/'.github/appearance/frozen-scope.json'
            record.parent.mkdir(parents=True)
            record.write_text(json.dumps(guard.frozen_state(root)))
            self.assertTrue(any('literal appearance property' in p for p in guard.check(root)))

if __name__=='__main__': unittest.main()
