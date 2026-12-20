/* Cookie username chỉ để hiển thị. Server kiểm tra thêm ownerProof (HttpOnly). */
const Auth = {
  get(n) {
    const m = document.cookie.match(new RegExp('(?:^|; )' + n + '=([^;]*)'));
    try { return m ? decodeURIComponent(m[1]) : null; }
    catch { return null; }
  },
  set(n, v, days = 7) {
    document.cookie = `${n}=${encodeURIComponent(v)};path=/;max-age=${days * 86400};SameSite=Lax`;
  },
  del(n) { document.cookie = `${n}=;path=/;max-age=0`; },
  user() { return this.get('username'); }
};

const CATEGORIES = ['Phong cảnh', 'Chân dung', 'Kiến trúc', 'Ẩm thực', 'Đường phố'];
const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

/* ===== Navbar (render chung cho mọi trang) ===== */
async function verifiedViewer() {
  const user = Auth.user();
  if (!user) return null;
  try {
    const response = await fetch('/api/my-posts', {method: 'HEAD', cache: 'no-store'});
    return response.ok && user === Auth.user() ? user : null;
  } catch {
    return null;
  }
}

// Báo cho các tab cùng website khi đổi phiên, không gửi tên hay dữ liệu cá nhân.
const sessionEvents = 'BroadcastChannel' in window ? new BroadcastChannel('pixelshare-session') : null;
sessionEvents?.addEventListener('message', () => location.reload());
window.addEventListener('pageshow', e => { if (e.persisted) location.reload(); });

function renderNavbar(active, user) {
  const params = new URLSearchParams(location.search);
  const q = params.get('q') || '';
  const cat = params.get('cat') || '';
  const authHtml = user
      ? `<span class="who" title="${esc(user)}">${esc(user)}</span><button class="btn" id="btn-logout">Đăng xuất</button>`
      : `<button class="btn" data-auth="login">Đăng nhập</button><button class="btn btn-primary" data-auth="register">Đăng ký</button>`;

  // Giữ lại từ khoá tìm kiếm hiện tại khi bấm sang 1 category khác
  const withQ = url => q ? url + (url.includes('?') ? '&' : '?') + 'q=' + encodeURIComponent(q) : url;

  document.getElementById('navbar').innerHTML = `
  <header class="nav"><div class="nav-in">
    <a class="logo" href="index.html">pixel<span>share</span></a>
    <form class="search" id="search" role="search">
      <input type="search" name="q" value="${esc(q)}" placeholder="Tìm bài viết, tác giả…" aria-label="Tìm kiếm">
    </form>
    <nav class="menu">
      <a href="${withQ('index.html')}" class="${active === 'home' && !cat ? 'on' : ''}">Home</a>
      <div class="dd"><button type="button" aria-haspopup="true">Category ▾${cat ? ` <small style="opacity:.7">(${esc(cat)})</small>` : ''}</button>
        <ul>
          <li><a href="${withQ('index.html')}" class="${!cat ? 'on' : ''}">Tất cả</a></li>
          ${CATEGORIES.map(c => `<li><a href="${withQ('index.html?cat=' + encodeURIComponent(c))}" class="${cat === c ? 'on' : ''}">${c}</a></li>`).join('')}
        </ul>
      </div>
      <a href="upload.html" class="${active === 'upload' ? 'on' : ''}">Upload</a>
      ${user ? `<a href="my-posts.html" ${active === 'mine' ? 'class="on" aria-current="page"' : ''}>Bài viết của tôi</a>` : ''}
    </nav>
    <div class="auth">${authHtml}</div>
  </div></header>`;

  document.getElementById('search').addEventListener('submit', e => {
    e.preventDefault();
    const v = e.target.q.value.trim();
    // Giữ lại category đang chọn khi tìm kiếm, thay vì mất bộ lọc như trước
    const qp = new URLSearchParams();
    if (v) qp.set('q', v);
    if (cat) qp.set('cat', cat);
    location.href = 'index.html' + (qp.toString() ? '?' + qp.toString() : '');
  });
  document.querySelectorAll('[data-auth]').forEach(b => b.onclick = () => openAuthModal(b.dataset.auth));
  const out = document.getElementById('btn-logout');
  if (out) {
    out.onclick = async () => {
      out.disabled = true;
      try {
        const response = await fetch('/logout', {cache: 'no-store'});
        if (!response.ok) throw new Error();
        sessionEvents?.postMessage('logout');
        location.replace('/index.html');
      } catch {
        out.disabled = false;
        alert('Không thể đăng xuất. Vui lòng kiểm tra kết nối và thử lại.');
      }
    };
  }
}

/* ===== Modal dùng thẻ <dialog> ===== */
function openModal(html, wide) {
  let d = document.getElementById('modal');
  if (!d) {
    d = document.createElement('dialog');
    d.id = 'modal';
    d.addEventListener('click', e => { if (e.target === d) d.close(); }); // bấm nền để đóng
    document.body.appendChild(d);
  }
  d.style.maxWidth = wide ? 'min(92vw,760px)' : '';
  d.innerHTML = html;
  d.querySelectorAll('[data-close]').forEach(b => b.onclick = () => d.close());
  d.querySelectorAll('[data-auth]').forEach(b => b.onclick = () => openAuthModal(b.dataset.auth));
  if (!d.open) d.showModal();
  return d;
}

/* Modal yêu cầu đăng nhập (dành cho Guest) */
function openLoginRequired() {
  openModal(`<div class="m-body">
    <h2>Cần đăng nhập để xem</h2>
    <p>Bạn cần Đăng ký/Đăng nhập để xem nội dung bài viết của người khác.</p>
    <div class="m-actions">
      <button class="btn btn-primary" data-auth="login">Đăng nhập</button>
      <button class="btn" data-auth="register">Đăng ký</button>
      <button class="btn" data-close>Để sau</button>
    </div></div>`);
}

/* Modal đăng nhập / đăng ký */
function openAuthModal(mode = 'login') {
  const isLogin = mode === 'login';
  const d = openModal(`<form class="m-body" id="auth-form">
    <h2>${isLogin ? 'Đăng nhập' : 'Tạo tài khoản'}</h2>
    <div class="field"><label for="u">Tên người dùng</label><input id="u" name="username" type="text" required autocomplete="username"></div>
    <div class="field"><label for="p">Mật khẩu</label><input id="p" name="password" type="password" required minlength="4" autocomplete="${isLogin ? 'current-password' : 'new-password'}"></div>
    <div class="m-actions">
      <button class="btn btn-primary" type="submit">${isLogin ? 'Đăng nhập' : 'Đăng ký'}</button>
      <button class="btn" type="button" data-auth="${isLogin ? 'register' : 'login'}">${isLogin ? 'Chưa có tài khoản?' : 'Đã có tài khoản?'}</button>
    </div></form>`);
  d.querySelector('#u').focus();
  d.querySelector('#auth-form').onsubmit = e => {
    e.preventDefault();

    // Gom dữ liệu từ Form
    const formData = new URLSearchParams(new FormData(e.target)).toString();

    // Gọi thẳng xuống Java Server của bạn
    const endpoint = isLogin ? '/login' : '/register';

    fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded'
      },
      body: formData
    })
        .then(response => {
          if (response.redirected) {
            if (!isLogin) {
              // Nếu là Đăng ký: Báo thành công và chuyển thẳng sang form Đăng nhập
              alert("Đăng ký thành công! Hãy đăng nhập để tiếp tục.");
              openAuthModal('login');
            } else {
              // Nếu là Đăng nhập: Tải lại trang để Cookie có hiệu lực
              sessionEvents?.postMessage('login');
              location.reload();
            }
          } else {
            alert("Sai tài khoản hoặc mật khẩu (hoặc tài khoản đã tồn tại)!");
          }
        })
        .catch(err => console.error(err));
  };
}

/* ===== Thẻ bài viết, Slider và thao tác xóa dùng chung cho hai trang ===== */
function postImages(post) {
  return post.image.split(',').filter(url => url.trim());
}

const trashIcon = `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor"
    stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/>
</svg>`;

function renderPosts(posts, user, reload, personal = false) {
  const grid = document.getElementById('grid');
  if (!posts.length) {
    grid.innerHTML = `<p class="empty">${personal ? 'Không có bài viết phù hợp.' : 'Không có bài viết nào.'}</p>`;
    return;
  }

  grid.innerHTML = posts.map(p => {
    const images = postImages(p);
    return `<article class="card ${user ? '' : 'locked'}" data-id="${esc(p.id)}">
      <div class="thumb">
        <img src="${esc(images[0] || '')}" alt="${user ? esc(p.title) : ''}" loading="lazy">
        ${user ? '' : '<div class="lock">Đăng nhập để xem</div>'}
        ${personal && images.length > 1 ? `<span class="photo-badge">${images.length} ảnh</span>` : ''}
      </div>
      <div class="info">
        <h3><button class="card-open" type="button">${esc(p.title)}</button></h3>
        <div class="card-meta">
          <p>${personal ? esc(p.category) : 'bởi ' + esc(p.author)}</p>
          ${personal && p.canDelete ? `<button type="button" class="card-delete" aria-label="Xóa bài ${esc(p.title)}">${trashIcon} Xóa bài</button>` : ''}
        </div>
      </div>
    </article>`;
  }).join('');

  // Bấm ở bất kỳ đâu trên thẻ đều mở Modal, trừ nút xóa và biểu tượng bên trong.
  grid.querySelectorAll('.card').forEach((card, index) => {
    const post = posts[index];
    card.onclick = event => {
      const remove = event.target.closest('.card-delete');
      if (remove) return deletePost(post, remove, reload);
      if (!user) return openLoginRequired();
      openPost(post, reload);
    };
  });
}

function openPost(post, reload) {
  const images = postImages(post);
  const image = `<img id="modal-slider-img" class="m-img" src="${esc(images[0] || '')}" alt="${esc(post.title)}">`;
  const slider = images.length > 1 ? `<div class="slider">
    ${image}
    <button id="modal-prev" aria-label="Ảnh trước">❮</button>
    <button id="modal-next" aria-label="Ảnh sau">❯</button>
    <span id="modal-counter" aria-live="polite">1 / ${images.length}</span>
  </div>` : image;

  const dialog = openModal(`
    ${slider}
    <div class="m-body">
      <h2>${esc(post.title)}</h2>
      <p>${esc(post.author)} · ${esc(post.category)}</p>
      <p class="description">${esc(post.description)}</p>
      ${post.canDelete ? `<div class="m-actions"><button type="button" class="btn btn-danger" id="delete-post">${trashIcon} Xóa bài viết</button></div>` : ''}
    </div>
    <button class="btn m-close" data-close aria-label="Đóng">✕</button>
  `, true);

  const remove = dialog.querySelector('#delete-post');
  if (remove) remove.onclick = () => deletePost(post, remove, reload);
  if (images.length > 1) {
    let current = 0;
    function move(step) {
      // Quay vòng ở cả hai đầu danh sách ảnh.
      current = (current + step + images.length) % images.length;
      dialog.querySelector('#modal-slider-img').src = images[current];
      dialog.querySelector('#modal-counter').textContent = `${current + 1} / ${images.length}`;
    }
    dialog.querySelector('#modal-prev').onclick = () => move(-1);
    dialog.querySelector('#modal-next').onclick = () => move(1);
  }
}

async function deletePost(post, button, reload) {
  if (!confirm('Xóa bài viết “' + post.title + '” và các ảnh kèm theo? Thao tác này không thể hoàn tác.')) return;
  button.disabled = true;
  try {
    const response = await fetch('/api/posts/' + encodeURIComponent(post.id), {method: 'DELETE'});
    const message = await response.text();
    if (!response.ok && response.status !== 404) {
      // DELETE cũ dùng 403 cho cả trường hợp hết phiên và sai tác giả.
      if (response.status === 403 && !await verifiedViewer()) {
        location.reload();
        return;
      }
      alert(message || 'Không thể xóa bài viết.');
      return;
    }
    button.closest('dialog')?.close();
    const notice = document.getElementById('post-message');
    notice.textContent = message;
    notice.hidden = false;
    await reload();
  } catch {
    alert('Không thể kết nối đến máy chủ. Vui lòng thử lại.');
  } finally {
    button.disabled = false;
  }
}
