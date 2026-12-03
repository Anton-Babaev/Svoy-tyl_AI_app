from django import forms
from django.contrib.auth.models import User
from members.models import Member


class MemberRegistrationForm(forms.ModelForm):
    """Упрощённая форма регистрации — только ФИО, email и пароль"""
    password = forms.CharField(
        widget=forms.PasswordInput(attrs={'class': 'form-control', 'placeholder': 'Придумайте пароль'}),
        label='Пароль',
        min_length=8
    )
    password_confirm = forms.CharField(
        widget=forms.PasswordInput(attrs={'class': 'form-control', 'placeholder': 'Повторите пароль'}),
        label='Подтверждение пароля'
    )
    agreement = forms.BooleanField(
        required=False,
        label='Я даю согласие на обработку персональных данных',
        widget=forms.CheckboxInput(attrs={'class': 'form-check-input'})
    )

    class Meta:
        model = Member
        fields = [
            'director_fullname',
            'email',
        ]
        labels = {
            'director_fullname': 'Ваше ФИО',
            'email': 'Электронная почта',
        }
        widgets = {
            'director_fullname': forms.TextInput(attrs={
                'class': 'form-control',
                'placeholder': 'Иванов Иван Иванович'
            }),
            'email': forms.EmailInput(attrs={
                'class': 'form-control',
                'placeholder': 'ivanov@example.com'
            }),
        }
    
    def clean_email(self):
        """Проверяем, что email не занят"""
        email = self.cleaned_data.get('email')
        if User.objects.filter(username=email).exists():
            raise forms.ValidationError('Пользователь с таким email уже зарегистрирован')
        if Member.objects.filter(email=email).exists():
            raise forms.ValidationError('Член с таким email уже существует')
        return email
    
    def clean(self):
        """Проверка совпадения паролей и согласия"""
        cleaned_data = super().clean()
        password = cleaned_data.get('password')
        password_confirm = cleaned_data.get('password_confirm')
        
        if password and password_confirm and password != password_confirm:
            raise forms.ValidationError('Пароли не совпадают')
        
        # Согласие проверяем, но не блокируем форму — оно управляется через JS
        agreement = cleaned_data.get('agreement')
        if not agreement:
            raise forms.ValidationError('Необходимо дать согласие на обработку персональных данных')
        
        return cleaned_data
