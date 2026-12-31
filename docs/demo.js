'use strict';

(() => {
  const video = document.getElementById('demo-video');
  const play = document.getElementById('play');
  const error = document.getElementById('playback-error');
  const project = document.getElementById('project');
  const list = document.getElementById('screens');
  const shot = document.getElementById('shot');
  const preview = shot.querySelector('img');
  const languages = document.querySelectorAll('[data-language]');
  const translatable = document.querySelectorAll('[data-text]');

  // The HTML is the complete Chinese version, including working links without JavaScript.
  const zh = {
    lang: 'zh-CN',
    pageTitle: document.title,
    videoLabel: video.getAttribute('aria-label'),
    playLabel: play.getAttribute('aria-label'),
    screenLabel: list.getAttribute('aria-label'),
    languageLabel: '网页语言',
    project: project.href
  };
  translatable.forEach(el => { zh[el.dataset.text] = el.textContent; });

  const messages = {
    zh,
    en: {
      lang: 'en',
      jumpmove: 'Move the card',
      jumpexample: 'Hear an example',
      jumpfavorite: 'Save and flip',
      jumpbubble: 'Minimize',
      jumpundo: 'Mark and undo',
      jumphandoff: 'Continue in app',
      pageTitle: 'Cijian 2.0.0 — Floating study on Android',
      languageLabel: 'Page language',
      title: 'Study Japanese',
      titleEnd: 'in a floating card.',
      intro: 'Open a floating card and drag it out of the way. Listen to an example, minimize the card, then pick up the same word in the app.',
      videoLabel: 'Cijian 2.0.0 floating study demo on Android',
      playLabel: 'Play the demo',
      recording: 'Cijian 2.0.0 · 43.5 s · 60 fps',
      audio: 'The demo recreates gestures using screens and floating cards from 2.0.0 with sample data. Readings come from the author’s earlier phone recording of the same words and example. Voices vary by device.',
      save: 'Download MP4',
      error: 'Video unavailable. Download the MP4 or browse the screenshots below.',
      download: 'Download Android APK',
      github: 'Project on GitHub',
      project: 'https://github.com/Myles-Li/Cijian/blob/main/README.en.md',
      note: 'The author has been busy lately and has had limited time to test 2.0.0 on a physical phone. Before updating, export your study records and keep a copy of the JSON file off your phone.',
      screens: 'Explore Cijian',
      scope: 'Choose a screen, then tap the image to enlarge it. The interface supports Chinese, English and Japanese. Definitions and example translations are in Chinese.',
      screenLabel: 'App screenshots',
      detail: 'Examples in the floating window',
      home: 'Study range and progress',
      browse: 'In-app browsing',
      review: 'Recall and self-assessment',
      settings: 'Speech settings',
      palette: 'Theme colors',
      float: 'Floating vocabulary card',
      expand: 'View full size ↗',
      notes: 'Demo notes',
      release: 'Release notes and checksum'
    },
    ja: {
      lang: 'ja',
      jumpmove: 'カードを移動',
      jumpexample: '例文を聞く',
      jumpfavorite: 'お気に入りと次の単語',
      jumpbubble: '小さくたたむ',
      jumpundo: '登録を取り消す',
      jumphandoff: 'アプリで続ける',
      pageTitle: '词间 · Cijian 2.0.0 — フローティング学習デモ',
      languageLabel: 'ページの言語',
      title: 'アプリを開いたまま、',
      titleEnd: '日本語を学ぶ。',
      intro: '半透明の単語カードを好きな位置に移動。例文を聞いたら小さくたたみ、気になる単語はアプリでじっくり学べます。',
      videoLabel: '词间 2.0.0 Android 版フローティング学習デモ',
      playLabel: 'デモを再生',
      recording: '词间 2.0.0 · 43.5 秒 · 60 fps',
      audio: '2.0.0 の画面と単語カードを重ねて操作を再現しました。学習記録はサンプルです。読み上げは作者が以前スマートフォンで録音した同じ単語と例文の音声です。声は端末により異なります。',
      save: 'MP4 を保存',
      error: '動画を再生できません。MP4 を保存するか、下のスクリーンショットをご覧ください。',
      download: 'Android 版 APK を入手',
      github: 'GitHub で見る',
      project: 'https://github.com/Myles-Li/Cijian/blob/main/README.ja.md',
      note: '作者は最近多忙のため、2.0.0 を実機で十分に試す時間が取れていません。更新前に学習記録を JSON 形式で書き出し、スマートフォン以外の場所にも保存してください。',
      screens: '画面で見る词间',
      scope: '項目を選んでスクリーンショットを切り替え、画像をタップすると拡大できます。表示言語は中国語、英語、日本語から選べます。単語と例文の訳は中国語です。',
      screenLabel: 'スクリーンショット',
      detail: 'フローティング表示で例文を確認',
      home: '学習範囲と進み具合',
      browse: 'アプリ内での単語閲覧',
      review: '復習と自己評価',
      settings: '読み上げの設定',
      palette: 'テーマカラー',
      float: 'フローティング単語カード',
      expand: '原寸で見る ↗',
      notes: 'デモについて',
      release: 'リリース情報とチェックサム'
    }
  };

  function selectShot(link) {
    list.querySelectorAll('[aria-current]').forEach(el => el.removeAttribute('aria-current'));
    link.setAttribute('aria-current', 'true');
    const label = link.querySelector('span').textContent;
    preview.alt = label;
    if (shot.href !== link.href) {
      shot.href = link.href;
      preview.src = link.href;
    }
  }
  list.querySelectorAll('a').forEach(link => {
    link.addEventListener('click', event => {
      if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      event.preventDefault();
      selectShot(link);
    });
  });

  function selectLanguage(language) {
    const text = messages[language];
    document.documentElement.lang = text.lang;
    document.title = text.pageTitle;
    translatable.forEach(el => { el.textContent = text[el.dataset.text]; });
    languages.forEach(button => button.setAttribute('aria-pressed', button.dataset.language === language));
    document.querySelector('.languages').setAttribute('aria-label', text.languageLabel);
    video.setAttribute('aria-label', text.videoLabel);
    play.setAttribute('aria-label', text.playLabel);
    list.setAttribute('aria-label', text.screenLabel);
    project.href = text.project;
    selectShot(list.querySelector('[aria-current]'));
  }
  languages.forEach(button => button.addEventListener('click', () => selectLanguage(button.dataset.language)));
  const preferred = (navigator.language || 'zh').toLowerCase();
  selectLanguage(preferred.startsWith('ja') ? 'ja' : preferred.startsWith('zh') ? 'zh' : 'en');

  // Keep one video element, with native controls and the same playback position after language changes.
  const chapters = document.querySelector('.chapters');
  const jumps = Array.from(chapters.querySelectorAll('[data-start]'));
  chapters.hidden = false;
  function highlight() {
    const i = jumps.reduce((pick, item, n) => video.currentTime >= Number(item.dataset.start) ? n : pick, -1);
    jumps.forEach((item, n) => {
      if (i === n && !video.ended && video.currentTime > 0) item.setAttribute('aria-current', 'true');
      else item.removeAttribute('aria-current');
    });
  }
  jumps.forEach(item => item.addEventListener('click', () => {
    if (video.error) return;
    video.currentTime = Number(item.dataset.start);
    play.click();
    if (!video.getBoundingClientRect || video.getBoundingClientRect().bottom > innerHeight || video.getBoundingClientRect().top < 0) video.scrollIntoView({block:'center'});
  }));
  ['timeupdate','seeked','ended'].forEach(e => video.addEventListener(e,highlight));
  function unavailable() {
    chapters.hidden = true;
    error.hidden = false;
    play.hidden = true;
    video.controls = true;
  }
  video.addEventListener('error', unavailable);
  video.querySelector('source').addEventListener('error', unavailable);
  if (video.error || video.networkState === HTMLMediaElement.NETWORK_NO_SOURCE) {
    unavailable();
  } else {
    video.controls = false;
    play.hidden = false;
  }
  play.addEventListener('click', () => {
    play.hidden = true;
    video.controls = true;
    video.focus({preventScroll: true});
    const request = video.play();
    if (request) request.catch(() => {
      if (video.error) unavailable();
    });
  });
  video.addEventListener('playing', () => {
    error.hidden = true;
    play.hidden = true;
    video.controls = true;
  });
})();
