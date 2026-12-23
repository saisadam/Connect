(() => {
  const input = document.getElementById('post-file');
  const dialog = document.getElementById('crop-dialog');
  const img = document.getElementById('crop-img');
  let cropper, cropped = false;

  // Runs before your existing "change" code
  window.addEventListener('change', (e) => {
    if (e.target !== input || cropped || !input.files[0]) return;
    e.stopImmediatePropagation();

    img.src = URL.createObjectURL(input.files[0]);
    dialog.returnValue = '';
    dialog.showModal();
    cropper = new Cropper(img, {
      aspectRatio: 3 / 4,
      viewMode: 3,
      dragMode: 'move',
      autoCropArea: 1,
      cropBoxMovable: false,
      cropBoxResizable: false,
      toggleDragModeOnDblclick: false
    });
  }, true);

  dialog.addEventListener('close', () => {
    const canvas = dialog.returnValue === 'use' &&
      cropper.getCroppedCanvas({ width: 1080, height: 1440, fillColor: '#fff' });
    cropper.destroy();
    URL.revokeObjectURL(img.src);

    if (!canvas) {
      input.value = '';
      document.getElementById('image-remove').click();
      return;
    }

    canvas.toBlob((blob) => {
      const data = new DataTransfer();
      data.items.add(new File([blob], 'post.jpg', { type: 'image/jpeg' }));
      input.files = data.files;

      // Hand the cropped photo to your existing code
      cropped = true;
      input.dispatchEvent(new Event('change', { bubbles: true }));
      cropped = false;
    }, 'image/jpeg', 0.9);
  });
})();